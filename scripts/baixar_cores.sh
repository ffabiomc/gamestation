#!/usr/bin/env bash
# Baixa os cores libretro (Snes9x e Genesis Plus GX, PPSSPP e PCSX ReARMed) e coloca em jniLibs.
set -euo pipefail
BASE="https://buildbot.libretro.com/nightly/android/latest"
DEST="$(cd "$(dirname "$0")/.." && pwd)/app/src/main/jniLibs"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
for abi in arm64-v8a armeabi-v7a; do
  mkdir -p "$DEST/$abi" "$TMP/$abi"
  for core in snes9x genesis_plus_gx ppsspp pcsx_rearmed; do
    curl -fsSL "$BASE/$abi/${core}_libretro_android.so.zip" -o "$TMP/$abi/$core.zip"
    unzip -qo "$TMP/$abi/$core.zip" -d "$TMP/$abi"
    cp "$TMP/$abi/${core}_libretro_android.so" "$DEST/$abi/lib${core}_libretro_android.so"
  done
done
echo "Cores salvos em $DEST"

ASSETS="$(dirname "$DEST")/assets/PPSSPP"
curl -fsSL --retry 3 https://buildbot.libretro.com/assets/system/PPSSPP.zip -o "$TMP/ppsspp-assets.zip"
python3 - "$TMP/ppsspp-assets.zip" "$ASSETS" <<'PY'
from pathlib import Path, PurePosixPath
import shutil
import sys
import zipfile

archive, destination = sys.argv[1:]
with zipfile.ZipFile(archive) as bundle:
    files = [entry for entry in bundle.infolist() if not entry.is_dir()]
    paths = [PurePosixPath(entry.filename) for entry in files]
    if not paths or any(p.is_absolute() or ".." in p.parts for p in paths):
        raise SystemExit("Pacote PPSSPP inválido")
    prefix = all(p.parts[0] == "PPSSPP" for p in paths)
    root = Path(destination)
    for entry, path in zip(files, paths):
        target = root.joinpath(*(path.parts[1:] if prefix else path.parts))
        target.parent.mkdir(parents=True, exist_ok=True)
        with bundle.open(entry) as source, target.open("wb") as output:
            shutil.copyfileobj(source, output)
    if not (root / "flash0").is_dir():
        raise SystemExit("Pacote PPSSPP sem flash0")
PY
