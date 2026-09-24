#!/usr/bin/env python3
"""Install the pinned official Google bundletool used by the ECOBOT publisher."""
import hashlib
from pathlib import Path
import urllib.request

ROOT = Path(__file__).resolve().parent.parent
DESTINATION = ROOT / '.tools/bundletool-all-1.18.1.jar'
SHA256 = '675786493983787ffa11550bdb7c0715679a44e1643f3ff980a529e9c822595c'
URL = 'https://github.com/google/bundletool/releases/download/1.18.1/bundletool-all-1.18.1.jar'
if DESTINATION.exists() and hashlib.sha256(DESTINATION.read_bytes()).hexdigest() == SHA256:
    print('bundletool 1.18.1 già verificato.')
else:
    with urllib.request.urlopen(URL, timeout=120) as response:
        data = response.read(40 * 1024 * 1024)
    if hashlib.sha256(data).hexdigest() != SHA256:
        raise SystemExit('Checksum bundletool non valido')
    DESTINATION.parent.mkdir(parents=True, exist_ok=True)
    temporary = DESTINATION.with_suffix('.tmp')
    temporary.write_bytes(data)
    temporary.replace(DESTINATION)
    print('bundletool 1.18.1 installato e verificato.')
