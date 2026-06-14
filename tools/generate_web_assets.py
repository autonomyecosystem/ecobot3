#!/usr/bin/env python3
import argparse
import gzip
import re
import zlib
from pathlib import Path

SOURCES = {
    'html_page': ('index.html', 'Pagina di controllo principale'),
    'vjoystick_js': ('virtualjoystick.js', 'VirtualJoystick library'),
}


def read_ino_defines(src: Path):
    defines = {}
    for ino in sorted(src.glob('*.ino')):
        for line in ino.read_text(encoding='utf-8', errors='replace').splitlines():
            stripped = line.strip()
            m = re.match(r'^#define\s+(\w+)', stripped)
            if m:
                defines[m.group(1)] = True
            m = re.match(r'^//\s*#define\s+(\w+)', stripped)
            if m:
                defines.setdefault(m.group(1), False)
        break
    return defines


def inject_flags(html: str, defines: dict) -> str:
    value = 'true' if defines.get('OPEN_AUTO_GUIDE', False) else 'false'
    snippet = '<!-- INO_FLAGS_START -->\n<script>\nvar OPEN_AUTO_GUIDE = %s;\n</script>\n<!-- INO_FLAGS_END -->' % value
    html = re.sub(r'<!-- INO_FLAGS_START -->.*?<!-- INO_FLAGS_END -->', '', html, flags=re.S)
    if '</head>' not in html:
        raise SystemExit('index.html missing </head>')
    return html.replace('</head>', snippet + '\n</head>', 1)


def c_array(name: str, data: bytes, crc: int, comment: str) -> str:
    lines = [
        f'// {comment}',
        f'// Size: {len(data)} bytes | CRC32: 0x{crc:08X}',
        f'static const uint8_t {name}[] = {{',
    ]
    for i in range(0, len(data), 16):
        lines.append('  ' + ', '.join(f'0x{b:02X}' for b in data[i:i+16]) + ',')
    lines += [
        '};',
        f'static const uint32_t {name}_CRC = 0x{crc:08X}UL;',
        f'static const size_t {name}_SIZE = {len(data)}UL;',
        '',
    ]
    return '\n'.join(lines)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--src', default='assets')
    ap.add_argument('--out', default='main/web_assets.h')
    args = ap.parse_args()
    src = Path(args.src).resolve()
    out = Path(args.out).resolve()
    defines = read_ino_defines(src)
    pieces = ['#pragma once', '#include <stddef.h>', '#include <stdint.h>', '']
    for var, (filename, comment) in SOURCES.items():
        raw = (src / filename).read_bytes()
        if filename.endswith('.html'):
            text = raw.decode('utf-8')
            raw = inject_flags(text, defines).encode('utf-8')
        gz = gzip.compress(raw, mtime=0)
        pieces.append(c_array(var, gz, zlib.crc32(gz) & 0xffffffff, comment))
    out.write_text('\n'.join(pieces), encoding='ascii')
    print(f'wrote {out}')


if __name__ == '__main__':
    main()
