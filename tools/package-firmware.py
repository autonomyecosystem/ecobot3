#!/usr/bin/env python3
"""Bundle the three verified native build outputs for offline Android USB installation."""
import argparse
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BOARDS = ('d1mini_mx1919', 'esp12e_l293d', 'd1mini_dual_pwm')

def package(output):
    output = Path(output) / 'firmware'
    output.mkdir(parents=True, exist_ok=True)
    catalog = {'schema': 1, 'chip': 'ESP8266', 'flashBytes': 4194304, 'boards': []}
    for board in BOARDS:
        build = ROOT / 'build' / board
        app = build / f'ecobot3_{board}.bin'
        if not app.exists():
            raise SystemExit(f'Missing {app}. Run tools/build-firmware.sh {board} first.')
        firmware = app.read_bytes()
        assert 32 < len(firmware) <= 0x180000 and firmware[0] == 0xe9
        assert f'ecobot3_{board}\0'.encode() in firmware, 'Firmware board identity mismatch'
        parts = [(0, build/'bootloader/bootloader.bin'), (0x8000, build/'partition_table/partition-table.bin'),
                 (0xf000, build/'ota_data_initial.bin'), (0x20000, app)]
        # FF gaps explicitly reset NVS (0x9000..0xefff) and old Arduino data in this area.
        merged = bytearray(b'\xff' * (0x20000 + len(firmware)))
        previous = 0
        for offset, path in parts:
            data = path.read_bytes()
            assert offset >= previous and offset + len(data) <= len(merged), 'Overlapping images'
            merged[offset:offset+len(data)] = data
            previous = offset + len(data)
        (output / f'{board}.bin').write_bytes(merged)
        catalog['boards'].append({'id': board, 'file': f'{board}.bin', 'bytes': len(merged),
                                  'sha256': hashlib.sha256(merged).hexdigest(), 'offset': 0})
    (output/'catalog.json').write_text(json.dumps(catalog, indent=2)+'\n')
    print('Packaged three ESP8266 installation images with SHA-256 and reset NVS.')

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--out', required=True)
    package(parser.parse_args().out)
