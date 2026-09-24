#!/usr/bin/env bash
set -euo pipefail
adb_bin=${ADB:-adb}
output=${1:?Usage: ANDROID_SERIAL=phone ADB=/path/to/adb tools/capture-android-screen.sh output.png}
focus=$("$adb_bin" shell dumpsys window | rg 'mCurrentFocus=' || true)
if [[ "$focus" != *it.ecobot.controller/* ]]; then
  echo 'Open ECOBOT-3 in the foreground before capturing its screen.' >&2
  exit 1
fi
mkdir -p "$(dirname "$output")"
"$adb_bin" exec-out screencap -p > "$output"
echo "$output"
