#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
dest="$root/.tools"
sdk="$dest/ESP8266_RTOS_SDK"
revision=89a3f254b63819035f65d9c5dcdae8864f1a6a8a
mkdir -p "$dest"
if [ ! -d "$sdk/.git" ]; then
  git clone --branch v3.4 --depth 1 https://github.com/espressif/ESP8266_RTOS_SDK.git "$sdk"
fi
test "$(git -C "$sdk" rev-parse HEAD)" = "$revision"
# Only SDK submodules; libcoap's optional, unused tinydtls has a retired URL.
git -C "$sdk" submodule update --init
if [ ! -x "$dest/xtensa-lx106-elf/bin/xtensa-lx106-elf-gcc" ]; then
  archive="$dest/xtensa-linux.tar.gz"
  curl -fL --retry 3 https://dl.espressif.com/dl/xtensa-lx106-elf-gcc8_4_0-esp-2020r3-linux-amd64.tar.gz -o "$archive"
  printf '%s  %s\n' 0a1804b5e2231c6db8b72af6bc2a0f9a5b6994cfba29956d412651109f13fe7e "$archive" | sha256sum -c -
  tar -xzf "$archive" -C "$dest"
fi
# This legacy SDK needs Python 3.9 / pyparsing 2.3, isolated from system Python.
if [ ! -x "$dest/bootstrap/bin/uv" ]; then
  "${ECOBOT_BOOTSTRAP_PYTHON:-python3}" -m venv "$dest/bootstrap"
  "$dest/bootstrap/bin/python" -m pip install uv==0.8.22
fi
export UV_PYTHON_INSTALL_DIR="$dest/python" UV_CACHE_DIR="$dest/uv-cache"
"$dest/bootstrap/bin/uv" python install 3.9.23
if [ ! -x "$dest/venv/bin/python" ]; then
  "$dest/bootstrap/bin/uv" venv --python 3.9.23 "$dest/venv"
fi
"$dest/bootstrap/bin/uv" pip install --python "$dest/venv/bin/python" -r "$root/tools/firmware-requirements.txt"
printf 'Toolchain ready: %s\n' "$dest"
