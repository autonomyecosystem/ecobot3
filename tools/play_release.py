#!/usr/bin/env python3
"""ECOBOT-only Play publisher. Candidates, evidence and journal stay local."""
import argparse
import base64
from datetime import datetime, timezone
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding

ROOT = Path(__file__).resolve().parent.parent
PACKAGE = 'it.ecobot.controller'
# JDK 17 from JAVA_HOME, otherwise the first java on PATH.
JAVA = Path(os.environ['JAVA_HOME']) / 'bin/java' if os.environ.get('JAVA_HOME') else Path(shutil.which('java') or 'java')
BUNDLETOOL = ROOT / '.tools/bundletool-all-1.18.1.jar'
BUNDLETOOL_SHA = '675786493983787ffa11550bdb7c0715679a44e1643f3ff980a529e9c822595c'
API = 'https://androidpublisher.googleapis.com/androidpublisher/v3'
UPLOAD = 'https://androidpublisher.googleapis.com/upload/androidpublisher/v3'
TOKEN = 'https://oauth2.googleapis.com/token'


def digest(data):
    return hashlib.sha256(data).hexdigest()


def read_json(path):
    return json.loads(Path(path).read_text())


def write_json(path, value):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    fd, temporary = tempfile.mkstemp(dir=path.parent)
    try:
        with os.fdopen(fd, 'w') as handle:
            json.dump(value, handle, indent=2, ensure_ascii=False)
            handle.write('\n')
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(temporary, path)
    finally:
        Path(temporary).unlink(missing_ok=True)


def now():
    return datetime.now(timezone.utc).isoformat()


def run(command):
    result = subprocess.run([str(x) for x in command], capture_output=True, timeout=180)
    if result.returncode:
        raise ValueError(f'Verifica {Path(command[0]).name} fallita (exit {result.returncode})')
    return result.stdout.decode()


def source_digest():
    names = run(['git', '-C', ROOT, 'ls-files', '-z', '--cached', '--others', '--exclude-standard']).split('\0')
    entries = []
    for name in sorted(set(names)):
        if (name.startswith(('main/', 'assets/', 'config/', 'android/')) or
                name in ['CMakeLists.txt', 'Makefile', 'sdkconfig.defaults', 'partitions.csv', 'version.txt',
                         'tools/package-firmware.py', 'tools/build-firmware.sh', 'tools/generate_web_assets.py',
                         'store/privacy-it.html']):
            path = ROOT / name
            if path.is_file():
                entries.append([name, digest(path.read_bytes())])
    return digest(json.dumps(entries, separators=(',', ':')).encode())


def inspect_bundle(path, profile):
    path = Path(path).resolve(strict=True)
    if path.stat().st_size > 200 * 1024 * 1024:
        raise ValueError('Bundle oltre 200 MB')
    certificate = profile['ecobot'].get('uploadCertificateSha256') or ''
    if not re.fullmatch(r'[0-9A-F]{64}', certificate):
        raise ValueError('Certificato upload ECOBOT mancante')
    if digest(BUNDLETOOL.read_bytes()) != BUNDLETOOL_SHA:
        raise ValueError('bundletool assente o checksum diverso')
    run([JAVA, ROOT / 'tools/VerifyBundle.java', path, certificate])
    run([JAVA, '-jar', BUNDLETOOL, 'validate', f'--bundle={path}'])
    manifest = ET.fromstring(run([JAVA, '-jar', BUNDLETOOL, 'dump', 'manifest', f'--bundle={path}']))
    ns = '{http://schemas.android.com/apk/res/android}'
    sdk = manifest.find('uses-sdk')
    app = manifest.find('application')
    if (manifest.get('package') != PACKAGE or sdk is None or app is None or
            app.get(ns + 'debuggable') == 'true' or int(sdk.get(ns + 'targetSdkVersion', '0')) < 36):
        raise ValueError('Package, target SDK o variante release non validi')
    return dict(packageName=PACKAGE, versionCode=int(manifest.get(ns + 'versionCode', '0')),
                versionName=manifest.get(ns + 'versionName'), certificateSha256=certificate,
                sha256=digest(path.read_bytes()), bytes=path.stat().st_size)


def report_file(path):
    path = Path(path).resolve(strict=True)
    if not path.is_relative_to(ROOT):
        raise ValueError('Le evidenze devono essere archiviate nel progetto ECOBOT')
    return {'path': str(path.relative_to(ROOT)), 'sha256': digest(path.read_bytes())}


def prepare(bundle, profile, state_root):
    info = inspect_bundle(bundle, profile)
    if info['versionCode'] < 1:
        raise ValueError('VersionCode non valido')
    candidate_id = f"{info['versionCode']}-{info['sha256'][:16]}"
    folder = state_root / candidate_id
    if folder.exists():
        previous = read_json(folder / 'candidate.json')
        if previous['artifact'] != info or previous['sourceSha256'] != source_digest():
            raise ValueError('Candidato esistente diverso: ricostruire con nuova versione')
        return folder
    folder.mkdir(parents=True, mode=0o700)
    shutil.copyfile(bundle, folder / 'app-release.aab')
    (folder / 'app-release.aab').chmod(0o400)
    candidate = dict(id=candidate_id, createdAt=now(), artifact=info, sourceSha256=source_digest(),
                     sourceCommit=run(['git', '-C', ROOT, 'rev-parse', 'HEAD']).strip(),
                     sourceDirty=bool(run(['git', '-C', ROOT, 'status', '--porcelain']).strip()))
    write_json(folder / 'candidate.json', candidate)
    checks = {name: {'status': 'pending', 'reports': []} for name in
              ['software', 'hardware', 'playSetup', 'internalPlayTest', 'productionAccess', 'rolloutHealth']}
    evidence = dict(packageName=PACKAGE, bundleSha256=info['sha256'], sourceSha256=candidate['sourceSha256'],
                    developerAccountId=profile.get('developerAccountId'), checks=checks)
    write_json(folder / 'evidence.json', evidence)
    write_json(folder / 'journal.json', {'state': 'prepared', 'history': []})
    return folder


def check_ready(candidate, evidence, profile, policy, track, fraction=None):
    blockers = []
    if policy.get('packageName') != PACKAGE or policy.get('enabled') is not True or policy.get('automaticReleaseAfterChecks') is not True:
        blockers.append('delega_disabilitata')
    if profile.get('packageName') != PACKAGE:
        blockers.append('package_configurazione')
    developer = profile.get('developerAccountId')
    if profile.get('ecobot', {}).get('automaticPublishingEnabled') is not True:
        blockers.append('pubblicazione_automatica_disabilitata')
    if developer != policy.get('developerAccountId'):
        blockers.append('account_diverso_dalla_delega')
    if (not isinstance(developer, str) or not re.fullmatch(r'\d{10,30}', developer) or
            profile.get('ecobot', {}).get('playEnrollmentVerified') is not True):
        blockers.append('registrazione_account_console')
    artifact = candidate['artifact']
    if evidence.get('packageName') != PACKAGE or evidence.get('bundleSha256') != artifact['sha256']:
        blockers.append('evidenze_candidato_diverso')
    if evidence.get('sourceSha256') != candidate['sourceSha256']:
        blockers.append('evidenze_sorgenti_diverse')
    if evidence.get('developerAccountId') != developer:
        blockers.append('evidenze_account_diverso')
    # Mandatory checks cannot be removed by editing the policy file.
    names = ['software', 'hardware', 'playSetup']
    if track == 'production':
        names += ['internalPlayTest', 'productionAccess']
    if fraction in [25, 50, 100]:
        names += ['rolloutHealth']
    for name in names:
        check = evidence.get('checks', {}).get(name, {})
        try:
            age = time.time() - datetime.fromisoformat(check['checkedAt']).timestamp()
            ttl = 86400 if name == 'rolloutHealth' else 30 * 86400
            if check.get('status') != 'passed' or not check.get('reviewedBy') or not 0 <= age <= ttl:
                raise ValueError()
            if name == 'rolloutHealth' and check.get('nextPercentage') != fraction:
                raise ValueError()
            reports = check.get('reports', [])
            if not reports:
                raise ValueError()
            for report in reports:
                path = (ROOT / report['path']).resolve(strict=True)
                if not path.is_relative_to(ROOT) or digest(path.read_bytes()) != report['sha256']:
                    raise ValueError()
        except (KeyError, ValueError, TypeError, OSError):
            blockers.append(name)
    return blockers


class ApiError(Exception):
    def __init__(self, status, operation):
        super().__init__(f'Google HTTP {status}: {operation}')
        self.status = status


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


class PlayApi:
    def __init__(self, reference):
        file = Path(reference['credentialsFile'])
        if file.stat().st_mode & 0o077:
            raise ValueError('Credenziale Google richiede permessi 0600')
        credential = read_json(file)
        if (credential.get('type') != 'service_account' or credential.get('token_uri') != TOKEN or
                credential.get('client_email') != reference['clientEmail'] or
                # A service account e-mail is <name>@<project>.iam.gserviceaccount.com.
                credential.get('project_id') != reference['clientEmail'].split('@')[-1].split('.')[0]):
            raise ValueError('Identità publisher diversa dal profilo')
        encode = lambda raw: base64.urlsafe_b64encode(raw).rstrip(b'=')
        stamp = int(time.time())
        claims = {'iss': credential['client_email'], 'aud': TOKEN,
                  'scope': 'https://www.googleapis.com/auth/androidpublisher', 'iat': stamp - 10, 'exp': stamp + 3600}
        message = encode(b'{"alg":"RS256","typ":"JWT"}') + b'.' + encode(json.dumps(claims).encode())
        key = serialization.load_pem_private_key(credential['private_key'].encode(), password=None)
        signature = key.sign(message, padding.PKCS1v15(), hashes.SHA256())
        assertion = (message + b'.' + encode(signature)).decode()
        self.opener = urllib.request.build_opener(NoRedirect)
        self.token = None
        token = self._request('POST', TOKEN, urllib.parse.urlencode({
            'grant_type': 'urn:ietf:params:oauth:grant-type:jwt-bearer', 'assertion': assertion}).encode(),
            'application/x-www-form-urlencoded', 'oauth')
        self.token = token['access_token']

    def _request(self, method, url, body=None, content_type='application/json', operation='api'):
        parsed = urllib.parse.urlsplit(url)
        if parsed.scheme != 'https' or parsed.netloc not in ['oauth2.googleapis.com', 'androidpublisher.googleapis.com']:
            raise ValueError('Destinazione Google non autorizzata')
        headers = {'Content-Type': content_type, 'Accept': 'application/json'}
        if self.token:
            headers['Authorization'] = 'Bearer ' + self.token
        request = urllib.request.Request(url, data=body, headers=headers, method=method)
        try:
            with self.opener.open(request, timeout=120) as response:
                raw = response.read(4 * 1024 * 1024 + 1)
                if len(raw) > 4 * 1024 * 1024:
                    raise ValueError('Risposta Google troppo grande')
                return json.loads(raw) if raw else {}
        except urllib.error.HTTPError as error:
            # Google errors can include details about the request. Do not log bodies.
            raise ApiError(error.code, operation) from None
        except (urllib.error.URLError, TimeoutError, OSError):
            raise RuntimeError('Esito rete incerto: riconciliare prima di ripetere') from None

    def request(self, method, suffix, value=None, upload=None):
        url = f'{UPLOAD if upload is not None else API}/applications/{PACKAGE}/edits{suffix}'
        body = upload if upload is not None else json.dumps(value).encode() if value is not None else None
        return self._request(method, url, body, 'application/octet-stream' if upload is not None else 'application/json', suffix)


def release_body(candidate, current, track, fraction=None, draft=False):
    version = str(candidate['artifact']['versionCode'])
    releases = current.get('releases', [])
    same = [r for r in releases if version in r.get('versionCodes', [])]
    if len(same) > 1:
        raise ValueError('Versione presente in più release: riconciliare in Console')
    if any(int(v) > int(version) for r in releases for v in r.get('versionCodes', [])):
        raise ValueError('Esiste una versione più recente sul track')
    if same and same[0].get('status') == 'completed':
        return None  # Idempotent: already delivered to this track.
    if draft:
        # A draft app (setup not finished in Console) accepts only draft releases
        # on closed tracks; Console completes declarations and sends it for review.
        if track != 'alpha' or fraction is not None:
            raise ValueError('La bozza si crea solo sul test chiuso (alpha)')
        if same and same[0].get('status') == 'draft':
            return None
        # An older draft never reached testers: the newer candidate replaces it.
        releases = [r for r in releases if r.get('status') != 'draft']
        if same or any(r.get('status') in ['draft', 'inProgress', 'halted'] for r in releases):
            raise ValueError('Il track contiene una release non conclusa: riconciliare in Console')
        return {'track': track, 'releases': [r for r in releases if r.get('status') == 'completed'] + [
            {'name': candidate['artifact']['versionName'], 'versionCodes': [version], 'status': 'draft',
             'releaseNotes': [{'language': 'it-IT', 'text': candidate['releaseNotes']}]}]}
    if track == 'production' and fraction is not None:
        if not same or same[0].get('status') != 'inProgress':
            raise ValueError('Nessun rollout attivo da avanzare')
        current_fraction = round(same[0].get('userFraction', 0) * 100)
        if {10: 25, 25: 50, 50: 100}.get(current_fraction) != fraction:
            raise ValueError('Avanzamento rollout non sequenziale')
        percent = fraction
    elif same and same[0].get('status') == 'draft' and same[0].get('versionCodes') == [version]:
        # The first bundle must be bootstrapped through Console; finish that
        # exact draft once its evidence passes, without reuploading the bundle.
        others = [r for r in releases if r is not same[0]]
        if any(r.get('status') != 'completed' for r in others):
            raise ValueError('Altre release non concluse sul track')
        percent = 100 if track != 'production' or not others else 10
    elif same:
        raise ValueError('Candidato già sul track: riconciliare o avanzare il rollout')
    else:
        if any(r.get('status') in ['draft', 'inProgress', 'halted'] for r in releases):
            raise ValueError('Il track contiene una release non conclusa: riconciliare in Console')
        percent = 100 if track != 'production' or not releases else 10
    release = {'name': candidate['artifact']['versionName'], 'versionCodes': [version],
               'status': 'completed' if percent == 100 else 'inProgress',
               'releaseNotes': [{'language': 'it-IT', 'text': candidate['releaseNotes']}]}
    if percent != 100:
        release['userFraction'] = percent / 100
    # Preserve completed releases during a staged update.
    preserved = [r for r in releases if r.get('status') == 'completed'] if percent < 100 else []
    return {'track': track, 'releases': preserved + [release]}


def publish(folder, candidate, api, track, recheck, fraction=None, draft=False):
    journal_path = folder / 'journal.json'
    journal = read_json(journal_path)
    if journal['state'] in ['executing', 'reconcile_required', 'conflict']:
        raise ValueError('Esito precedente incerto: usare reconcile')
    target = f'{track}:{"draft" if draft else fraction or "start"}'
    if journal['state'] == 'committed' and journal.get('target') == target:
        return journal
    recheck()
    artifact = (folder / 'app-release.aab').read_bytes()
    if digest(artifact) != candidate['artifact']['sha256']:
        raise ValueError('Artefatto modificato')
    journal.pop('commitAttemptedAt', None)
    journal.pop('expectedTrack', None)
    journal.update(state='executing', target=target, startedAt=now(), editId=None)
    journal.setdefault('history', []).append({'at': now(), 'event': 'started', 'target': target})
    write_json(journal_path, journal)  # Journal before any network mutation.
    committed = False
    try:
        edit = api.request('POST', '', {})['id']
        if not re.fullmatch(r'[A-Za-z0-9_-]+', edit):
            raise ValueError('ID edit Google non valido')
        journal['editId'] = edit
        write_json(journal_path, journal)
        current = api.request('GET', f'/{edit}/tracks/{track}')
        bundles = api.request('GET', f'/{edit}/bundles').get('bundles', [])
        version = candidate['artifact']['versionCode']
        existing = next((b for b in bundles if b.get('versionCode') == version), None)
        if existing and existing.get('sha256') != candidate['artifact']['sha256']:
            raise ValueError('VersionCode Google associato a un bundle diverso')
        body = release_body(candidate, current, track, fraction, draft)
        if body is None:
            if not existing:
                raise ValueError('Release esistente senza bundle verificabile')
            journal.update(state='committed', result='already_on_track', completedAt=now())
            return journal
        if not existing:
            if any(b.get('versionCode', 0) >= version for b in bundles):
                raise ValueError('VersionCode non crescente')
            uploaded = api.request('POST', f'/{edit}/bundles?uploadType=media', upload=artifact)
            if uploaded.get('versionCode') != version or uploaded.get('sha256') != candidate['artifact']['sha256']:
                raise ValueError('Google ha restituito versione o checksum inattesi')
        recheck()  # Evidence or policy could have changed during upload.
        api.request('PUT', f'/{edit}/tracks/{track}', body)
        api.request('POST', f'/{edit}:validate')
        journal['expectedTrack'] = body
        journal['commitAttemptedAt'] = now()
        write_json(journal_path, journal)
        api.request('POST', f'/{edit}:commit')
        committed = True
        journal.update(state='committed', completedAt=now(), result='accepted_by_google')
        journal['history'].append({'at': now(), 'event': 'commit_accepted', 'target': target})
        return journal
    except Exception:
        journal['state'] = 'reconcile_required'
        raise
    finally:
        write_json(journal_path, journal)
        # On ambiguous commit retain the edit ID and never retry automatically.
        if not committed and journal.get('editId') and not journal.get('commitAttemptedAt'):
            try:
                api.request('DELETE', '/' + journal['editId'])
            except Exception:
                pass


def reconcile(folder, candidate, api, track):
    journal = read_json(folder / 'journal.json')
    if journal.get('target') and journal['target'].split(':')[0] != track:
        raise ValueError('Riconciliare il track dell’operazione registrata')
    if journal['state'] == 'executing':
        journal['state'] = 'reconcile_required'
    # Creating a fresh edit discards this publisher's pending ECOBOT edit.
    # No bundle upload, track update or commit occurs in reconciliation.
    edit = api.request('POST', '', {})['id']
    if not re.fullmatch(r'[A-Za-z0-9_-]+', edit):
        raise ValueError('ID edit Google non valido')
    try:
        current = api.request('GET', f'/{edit}/tracks/{track}')
        bundles = api.request('GET', f'/{edit}/bundles').get('bundles', [])
        existing = next((b for b in bundles if b.get('versionCode') == candidate['artifact']['versionCode']), None)
        same = [r for r in current.get('releases', []) if str(candidate['artifact']['versionCode']) in r.get('versionCodes', [])]
        matches = existing and existing.get('sha256') == candidate['artifact']['sha256']
        expected = journal.get('expectedTrack', {}).get('releases', [])
        target = next((r for r in expected if str(candidate['artifact']['versionCode']) in r.get('versionCodes', [])), None)
        actual = same[0] if len(same) == 1 else None
        applied = matches and target and actual and all(actual.get(k) == target.get(k) for k in ['status', 'userFraction', 'versionCodes'])
        journal.update(reconciledAt=now(), observedTrack=current,
                       state='committed' if applied else 'reconciled_not_applied')
        if existing and not matches:
            journal['state'] = 'conflict'
        journal.setdefault('history', []).append({'at': now(), 'event': 'reconciled', 'state': journal['state']})
        write_json(folder / 'journal.json', journal)
        return journal
    finally:
        api.request('DELETE', '/' + edit)


GROUP_EMAIL = re.compile(r'[A-Za-z0-9._%+-]+@googlegroups\.com')


def set_testers(api, track, groups):
    """Add Google Groups to the testers of a closed track; never removes existing testers."""
    if track != 'alpha':
        raise ValueError('I gruppi di tester si impostano solo sul test chiuso (alpha)')
    if not groups or any(not GROUP_EMAIL.fullmatch(group) for group in groups):
        raise ValueError('Specificare gruppi Google validi (@googlegroups.com)')
    edit = api.request('POST', '', {})['id']
    if not re.fullmatch(r'[A-Za-z0-9_-]+', edit):
        raise ValueError('ID edit Google non valido')
    committed = False
    try:
        current = api.request('GET', f'/{edit}/testers/{track}')
        merged = list(dict.fromkeys(current.get('googleGroups', []) + groups))
        if merged == current.get('googleGroups', []):
            return {'track': track, 'googleGroups': merged, 'result': 'already_present'}
        api.request('PUT', f'/{edit}/testers/{track}', {**current, 'googleGroups': merged})
        api.request('POST', f'/{edit}:validate')
        api.request('POST', f'/{edit}:commit')
        committed = True
        return {'track': track, 'googleGroups': merged, 'result': 'accepted_by_google'}
    finally:
        if not committed:
            try:
                api.request('DELETE', '/' + edit)
            except Exception:
                pass


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['prepare', 'status', 'publish', 'reconcile', 'testers'])
    parser.add_argument('--bundle', type=Path)
    parser.add_argument('--candidate')
    parser.add_argument('--track', choices=['internal', 'alpha', 'production'], default='internal')
    parser.add_argument('--draft', action='store_true', help='Solo alpha: crea la release come bozza per un\'app in bozza')
    parser.add_argument('--group', action='append', default=[], help='Gruppo Google dei tester (solo testers --track alpha)')
    parser.add_argument('--percentage', type=int, choices=[25, 50, 100])
    args = parser.parse_args()
    if args.percentage is not None and args.track != 'production':
        raise ValueError('Le percentuali si applicano solo agli aggiornamenti in produzione')
    school = ROOT.parent / 'schoolassistant'
    data = (school / read_json(school / 'installation.json')['data']).resolve()
    state_root = data / 'ecobot-play'
    state_root.mkdir(parents=True, exist_ok=True, mode=0o700)
    profile = read_json(ROOT / 'store/play-account.json')
    with (state_root / '.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        if args.action == 'prepare':
            if not args.bundle:
                raise ValueError('Specificare --bundle')
            folder = prepare(args.bundle, profile, state_root)
            candidate = read_json(folder / 'candidate.json')
            notes = (ROOT / f'store/release-notes/{candidate["artifact"]["versionCode"]}/it-IT.txt').read_text().strip()
            if not 1 <= len(notes) <= 500:
                raise ValueError('Note release mancanti o oltre 500 caratteri')
            if candidate.get('releaseNotes') not in [None, notes]:
                raise ValueError('Note candidate diverse')
            candidate['releaseNotes'] = notes
            write_json(folder / 'candidate.json', candidate)
            print(json.dumps({'candidate': folder.name, 'directory': str(folder), 'state': 'prepared'}, indent=2))
            return
        if args.action == 'testers':
            # Tester lists do not depend on a candidate; only the test publisher is used.
            result = set_testers(PlayApi(profile['publishers']['test']), args.track, args.group)
            print(json.dumps(result, indent=2))
            return
        if not args.candidate or not re.fullmatch(r'[1-9][0-9]*-[a-f0-9]{16}', args.candidate):
            raise ValueError('Specificare --candidate VERSIONE-SHA16')
        folder = state_root / args.candidate
        candidate = read_json(folder / 'candidate.json')
        def blockers():
            current_profile = read_json(ROOT / 'store/play-account.json')
            result = check_ready(candidate, read_json(folder / 'evidence.json'), current_profile,
                                 read_json(ROOT / 'store/release-policy.json'), args.track, args.percentage)
            if source_digest() != candidate['sourceSha256']:
                result.append('sorgenti_modificate')
            if current_profile['ecobot']['uploadCertificateSha256'] != candidate['artifact']['certificateSha256']:
                result.append('certificato_configurato_diverso')
            if digest((folder / 'app-release.aab').read_bytes()) != candidate['artifact']['sha256']:
                result.append('bundle_modificato')
            return result
        if args.action == 'status':
            pending = blockers()
            print(json.dumps({'candidate': args.candidate, 'track': args.track, 'blockers': pending,
                              'ready': not pending, 'journal': read_json(folder / 'journal.json')}, indent=2))
            sys.exit(2 if pending else 0)
        def require_ready():
            pending = blockers()
            if pending:
                raise ValueError('Prerequisiti aperti: ' + ', '.join(pending))
        if args.action == 'publish':
            require_ready()  # No OAuth or Play side effect before local gates pass.
            inspect_bundle(folder / 'app-release.aab', profile)
        reference = profile['publishers']['production' if args.track == 'production' else 'test']
        api = PlayApi(reference)
        result = publish(folder, candidate, api, args.track, require_ready, args.percentage, args.draft) if args.action == 'publish' else reconcile(folder, candidate, api, args.track)
        print(json.dumps({'candidate': args.candidate, 'state': result['state'],
                          'result': result.get('result'), 'publicAvailabilityVerified': False}, indent=2))


if __name__ == '__main__':
    try:
        main()
    except (ValueError, OSError, RuntimeError, KeyError, ApiError, subprocess.TimeoutExpired) as error:
        # No raw OAuth/HTTP exceptions or credential objects in logs.
        print(str(error) if isinstance(error, (ValueError, RuntimeError, ApiError)) else
              'Operazione non completata: controllare configurazione e file locali.', file=sys.stderr)
        sys.exit(1)
