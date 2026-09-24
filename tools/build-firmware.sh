#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
board=${1:-d1mini_mx1919}
case "$board" in
  d1mini_mx1919|esp12e_l293d|d1mini_dual_pwm) ;;
  *) echo "Unknown board: $board" >&2; exit 2 ;;
esac
if [ "$#" -gt 0 ]; then shift; fi
export IDF_PATH="$root/.tools/ESP8266_RTOS_SDK"
export PATH="$root/.tools/venv/bin:$root/.tools/xtensa-lx106-elf/bin:$PATH"
export IDF_PYTHON_ENV_PATH="$root/.tools/venv"
build="$root/build/$board"
mkdir -p "$build"
cat "$root/sdkconfig.defaults" "$root/config/$board.defaults" > "$build/defaults"
if [ ! -f "$build/sdkconfig" ]; then cp "$build/defaults" "$build/sdkconfig"; fi
cd "$root"
exec python "$IDF_PATH/tools/idf.py" -B "$build" \
  -D "ECOBOT_BOARD=$board" \
  -D "SDKCONFIG=$build/sdkconfig" -D "SDKCONFIG_DEFAULTS=$build/defaults" \
  "${@:-build}"
