#!/usr/bin/env python3
"""Bind completed release build reports to an already frozen ECOBOT candidate."""
import argparse
from pathlib import Path
import re
import xml.etree.ElementTree as ET
from play_release import ROOT, read_json, write_json, source_digest, report_file, now, digest

parser = argparse.ArgumentParser()
parser.add_argument('--candidate', required=True)
parser.add_argument('--build-log', type=Path, default=ROOT / 'build/android-signed-release-build.log')
parser.add_argument('--publisher-log', type=Path, default=ROOT / 'build/play-publisher-tests.log')
args = parser.parse_args()
if not re.fullmatch(r'[1-9][0-9]*-[a-f0-9]{16}', args.candidate):
    raise SystemExit('ID candidato non valido')
school = ROOT.parent / 'schoolassistant'
data = (school / read_json(school / 'installation.json')['data']).resolve()
folder = data / 'ecobot-play' / args.candidate
candidate = read_json(folder / 'candidate.json')
if source_digest() != candidate['sourceSha256'] or digest((folder / 'app-release.aab').read_bytes()) != candidate['artifact']['sha256']:
    raise SystemExit('Sorgenti o bundle diversi dal candidato')
build_log = args.build_log.resolve()
publisher_log = args.publisher_log.resolve()
lint = ROOT / 'android/app/build/reports/lint-results-release.xml'
unit = sorted((ROOT / 'android/app/build/test-results/testReleaseUnitTest').glob('TEST-*.xml'))
if 'BUILD SUCCESSFUL' not in build_log.read_text() or not publisher_log.read_text().rstrip().endswith('OK'):
    raise SystemExit('Build o test publisher non superati')
tests = 0
for path in unit:
    suite = ET.parse(path).getroot()
    tests += int(suite.get('tests', '0'))
    if any(int(suite.get(key, '0')) != 0 for key in ['failures', 'errors', 'skipped']):
        raise SystemExit('JUnit incompleto o fallito')
if tests < 12 or any(issue.get('severity') in ['Error', 'Fatal'] for issue in ET.parse(lint).getroot()):
    raise SystemExit('Test mancanti o errori lint')
evidence = read_json(folder / 'evidence.json')
evidence['checks']['software'] = {'status': 'passed', 'checkedAt': now(),
    'reviewedBy': 'Codex: build release, JUnit, lint e test publisher eseguiti nella sessione autorizzata',
    'unitTests': tests, 'reports': [report_file(p) for p in [build_log, publisher_log, lint, *unit]]}
write_json(folder / 'evidence.json', evidence)
print(f'Evidenze software registrate per {args.candidate}; collaudi fisici e Play restano separati.')
