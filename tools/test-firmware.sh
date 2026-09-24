#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root"
mkdir -p build/tests
cc -std=c11 -Wall -Wextra -Werror -fsanitize=address,undefined -I main tests/firmware_test.c -lm -o build/tests/firmware_test
ASAN_OPTIONS=detect_leaks=0 ./build/tests/firmware_test
node tests/web_control.test.cjs
python3 tools/check-web-assets.py
