import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('play_release', Path(__file__).resolve().parents[1] / 'tools/play_release.py')
release = importlib.util.module_from_spec(spec)
spec.loader.exec_module(release)


class FakeGoogle:
    def __init__(self, candidate, fail_commit=False, wrong_hash=False):
        self.candidate = candidate
        self.calls = []
        self.track = {'track': 'internal', 'releases': []}
        self.bundles = []
        self.pending = None
        self.fail_commit = fail_commit
        self.wrong_hash = wrong_hash
        self.testers = {}

    def request(self, method, suffix, value=None, upload=None):
        self.calls.append((method, suffix))
        if method == 'POST' and suffix == '':
            return {'id': 'edit-1'}
        if method == 'GET' and '/testers/' in suffix:
            return self.testers
        if method == 'GET' and '/tracks/' in suffix:
            return self.track
        if method == 'GET' and suffix.endswith('/bundles'):
            return {'bundles': self.bundles}
        if upload is not None:
            row = {'versionCode': self.candidate['artifact']['versionCode'],
                   'sha256': 'wrong' if self.wrong_hash else release.digest(upload)}
            self.bundles.append(row)
            return row
        if method == 'PUT' and '/testers/' in suffix:
            self.pending_testers = value
            return value
        if method == 'PUT':
            self.pending = value
        if suffix.endswith(':commit'):
            if getattr(self, 'pending_testers', None) is not None:
                self.testers, self.pending_testers = self.pending_testers, None
                return {}
            self.track = self.pending
            if self.fail_commit:
                raise RuntimeError('Connection lost after server commit')
        return {}


class PublisherTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.folder = Path(self.temp.name)
        (self.folder / 'app-release.aab').write_bytes(b'candidate bytes')
        self.candidate = {'artifact': {'versionCode': 1, 'versionName': '1.0.0',
                                      'sha256': release.digest(b'candidate bytes')},
                          'sourceSha256': 'source', 'releaseNotes': 'Prima versione.'}
        release.write_json(self.folder / 'journal.json', {'state': 'prepared', 'history': []})

    def test_missing_gate_makes_zero_google_calls(self):
        api = FakeGoogle(self.candidate)
        def gate():
            raise ValueError('hardware')
        with self.assertRaisesRegex(ValueError, 'hardware'):
            release.publish(self.folder, self.candidate, api, 'internal', gate)
        self.assertEqual(api.calls, [])

    def test_modified_candidate_makes_zero_google_calls(self):
        (self.folder / 'app-release.aab').write_bytes(b'changed')
        api = FakeGoogle(self.candidate)
        with self.assertRaisesRegex(ValueError, 'Artefatto'):
            release.publish(self.folder, self.candidate, api, 'internal', lambda: None)
        self.assertEqual(api.calls, [])

    def test_success_is_idempotent(self):
        api = FakeGoogle(self.candidate)
        release.publish(self.folder, self.candidate, api, 'internal', lambda: None)
        count = len(api.calls)
        release.publish(self.folder, self.candidate, api, 'internal', lambda: None)
        self.assertEqual(len(api.calls), count)
        self.assertEqual(api.track['releases'][0]['versionCodes'], ['1'])

    def test_wrong_google_hash_never_sets_track_or_commits(self):
        api = FakeGoogle(self.candidate, wrong_hash=True)
        with self.assertRaises(ValueError):
            release.publish(self.folder, self.candidate, api, 'internal', lambda: None)
        self.assertFalse(any(method == 'PUT' or suffix.endswith(':commit') for method, suffix in api.calls))

    def test_console_bootstrap_draft_is_reused_without_upload(self):
        api = FakeGoogle(self.candidate)
        api.bundles = [{'versionCode': 1, 'sha256': self.candidate['artifact']['sha256']}]
        api.track = {'track': 'internal', 'releases': [{'status': 'draft', 'versionCodes': ['1']}]}
        release.publish(self.folder, self.candidate, api, 'internal', lambda: None)
        self.assertFalse(any('uploadType' in suffix for _, suffix in api.calls))
        self.assertEqual(api.track['releases'][0]['status'], 'completed')

    def test_revoked_gate_after_upload_never_sets_track(self):
        api = FakeGoogle(self.candidate)
        count = 0
        def gate():
            nonlocal count
            count += 1
            if count > 1:
                raise ValueError('delega disabilitata')
        with self.assertRaises(ValueError):
            release.publish(self.folder, self.candidate, api, 'internal', gate)
        self.assertFalse(any(method == 'PUT' for method, _ in api.calls))

    def test_ambiguous_commit_requires_reconciliation_without_reupload(self):
        api = FakeGoogle(self.candidate, fail_commit=True)
        with self.assertRaises(RuntimeError):
            release.publish(self.folder, self.candidate, api, 'internal', lambda: None)
        count = len(api.calls)
        with self.assertRaisesRegex(ValueError, 'incerto'):
            release.publish(self.folder, self.candidate, api, 'internal', lambda: None)
        self.assertEqual(len(api.calls), count)
        result = release.reconcile(self.folder, self.candidate, api, 'internal')
        self.assertEqual(result['state'], 'committed')
        new_calls = api.calls[count:]
        self.assertFalse(any(method == 'PUT' or ':commit' in suffix or 'uploadType' in suffix for method, suffix in new_calls))

    def test_rollout_preserves_old_version_and_requires_next_step(self):
        old = {'status': 'completed', 'versionCodes': ['1']}
        candidate = {**self.candidate, 'artifact': {'versionCode': 2, 'versionName': '1.1'}}
        first = release.release_body(candidate, {'releases': [old]}, 'production')
        self.assertIn(old, first['releases'])
        self.assertEqual(first['releases'][-1]['userFraction'], 0.1)
        with self.assertRaisesRegex(ValueError, 'sequenziale'):
            release.release_body(candidate, first, 'production', 100)
        second = release.release_body(candidate, first, 'production', 25)
        self.assertEqual(second['releases'][-1]['userFraction'], 0.25)
        initial = release.release_body(candidate, {'releases': []}, 'production')
        self.assertEqual(initial['releases'][0]['status'], 'completed')
        self.assertNotIn('userFraction', initial['releases'][0])

    def test_evidence_is_bound_to_account_hash_time_and_report_content(self):
        (self.folder / 'report.txt').write_text('Test realmente eseguito')
        check = {'status': 'passed', 'checkedAt': release.now(), 'reviewedBy': 'operatore',
                 'reports': [{'path': 'report.txt', 'sha256': release.digest((self.folder / 'report.txt').read_bytes())}]}
        evidence = {'packageName': release.PACKAGE, 'bundleSha256': self.candidate['artifact']['sha256'],
                    'sourceSha256': 'source', 'developerAccountId': '1234567890123456789',
                    'checks': {name: check for name in ['software', 'hardware', 'playSetup']}}
        profile = {'packageName': release.PACKAGE, 'developerAccountId': '1234567890123456789',
                   'ecobot': {'playEnrollmentVerified': True, 'automaticPublishingEnabled': True}}
        policy = {'packageName': release.PACKAGE, 'enabled': True, 'automaticReleaseAfterChecks': True,
                  'developerAccountId': '1234567890123456789'}
        with patch.object(release, 'ROOT', self.folder):
            self.assertEqual(release.check_ready(self.candidate, evidence, profile, policy, 'internal'), [])
            self.assertIn('internalPlayTest', release.check_ready(self.candidate, evidence, profile, policy, 'production'))
            evidence['developerAccountId'] = '9876543210987654321'
            self.assertIn('evidenze_account_diverso', release.check_ready(self.candidate, evidence, profile, policy, 'internal'))
            (self.folder / 'report.txt').write_text('Modificato dopo il controllo')
            self.assertIn('hardware', release.check_ready(self.candidate, evidence, profile, policy, 'internal'))
            policy['enabled'] = 'true'
            self.assertIn('delega_disabilitata', release.check_ready(self.candidate, evidence, profile, policy, 'internal'))
            evidence['developerAccountId'] = '1234567890123456789'
            policy['developerAccountId'] = '1111111111111111111'
            self.assertIn('account_diverso_dalla_delega', release.check_ready(self.candidate, evidence, profile, policy, 'internal'))

    def test_closed_track_testers_are_merged_and_validated(self):
        api = FakeGoogle(self.candidate)
        api.testers = {'googleGroups': ['scuola@googlegroups.com']}
        result = release.set_testers(api, 'alpha', ['testers-community@googlegroups.com'])
        self.assertEqual(result['result'], 'accepted_by_google')
        self.assertEqual(api.testers['googleGroups'], ['scuola@googlegroups.com', 'testers-community@googlegroups.com'])
        calls = len(api.calls)
        self.assertEqual(release.set_testers(api, 'alpha', ['testers-community@googlegroups.com'])['result'], 'already_present')
        self.assertFalse(any(m == 'PUT' or ':commit' in s for m, s in api.calls[calls:]))
        for track, groups in [('internal', ['a@googlegroups.com']), ('alpha', ['persona@gmail.com']), ('alpha', [])]:
            with self.assertRaises(ValueError):
                release.set_testers(api, track, groups)

    def test_closed_track_release_is_complete_like_internal(self):
        body = release.release_body(self.candidate, {'releases': []}, 'alpha')
        self.assertEqual(body['track'], 'alpha')
        self.assertEqual(body['releases'][0]['status'], 'completed')
        self.assertNotIn('userFraction', body['releases'][0])


    def test_draft_release_only_on_closed_track_and_is_idempotent(self):
        body = release.release_body(self.candidate, {'releases': []}, 'alpha', draft=True)
        self.assertEqual(body['releases'][-1]['status'], 'draft')
        self.assertIsNone(release.release_body(self.candidate, body, 'alpha', draft=True))
        finished = release.release_body(self.candidate, body, 'alpha')
        self.assertEqual(finished['releases'][-1]['status'], 'completed')
        for track in ['internal', 'production']:
            with self.assertRaises(ValueError):
                release.release_body(self.candidate, {'releases': []}, track, draft=True)
        older = {'releases': [{'status': 'draft', 'versionCodes': ['0'], 'name': 'vecchia'}]}
        replaced = release.release_body(self.candidate, older, 'alpha', draft=True)
        self.assertEqual([r['versionCodes'] for r in replaced['releases']], [['1']])
        with self.assertRaises(ValueError):
            release.release_body(self.candidate, {'releases': [{'status': 'inProgress', 'versionCodes': ['0']}]}, 'alpha', draft=True)


if __name__ == '__main__':
    unittest.main()
