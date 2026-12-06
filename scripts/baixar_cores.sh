#!/usr/bin/env bash
# Baixa os cores libretro (Snes9x e Genesis Plus GX) e coloca em jniLibs.
set -euo pipefail
BASE="https://buildbot.libretro.com/nightly/android/latest"
DEST="$(cd "$(dirname "$0")/.." && pwd)/app/src/main/jniLibs"
TMP="$(mktemp -d)"
for abi in arm64-v8a armeabi-v7a; do
  mkdir -p "$DEST/$abi" "$TMP/$abi"
  for core in snes9x genesis_plus_gx; do
    curl -fsSL "$BASE/$abi/${core}_libretro_android.so.zip" -o "$TMP/$abi/$core.zip"
    unzip -qo "$TMP/$abi/$core.zip" -d "$TMP/$abi"
    cp "$TMP/$abi/${core}_libretro_android.so" "$DEST/$abi/lib${core}_libretro_android.so"
  done
done
echo "Cores salvos em $DEST"
