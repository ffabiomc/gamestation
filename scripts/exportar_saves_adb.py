#!/usr/bin/env python3
"""Exporta saves de uma instalação de teste existente via ADB."""
import argparse
import io
from pathlib import Path
import subprocess
import tarfile
import zipfile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", help="Identificador exibido por adb devices")
    parser.add_argument("--saida", type=Path, default=Path("GameStation-partidas.zip"))
    args = parser.parse_args()
    folders = ("estados", "saves", "estados-psp", "saves-psp", "estados-ps1", "saves-ps1")
    adb = ["adb"] + (["-s", args.serial] if args.serial else [])
    command = adb + ["exec-out", "run-as", "com.gamestation.app"]
    available = subprocess.run(command + ["ls", "files"], capture_output=True, check=True).stdout.decode().splitlines()
    included = [name for name in folders if name in available]
    if not included:
        parser.exit(1, "Nenhuma pasta de partidas encontrada. Confira o aparelho e a instalação.\n")
    data = subprocess.run(command + ["tar", "-c", "-f", "-", "-C", "files", *included],
                          capture_output=True, check=True).stdout
    with tarfile.open(fileobj=io.BytesIO(data), mode="r:") as source:
        files = [member for member in source.getmembers() if member.isfile()]
        if not files:
            parser.exit(1, "Nenhuma partida salva encontrada.\n")
        with zipfile.ZipFile(args.saida, "x", compression=zipfile.ZIP_DEFLATED) as target:
            for member in files:
                target.writestr(member.name, source.extractfile(member).read())
    print(f"{len(files)} arquivos exportados para {args.saida}")


if __name__ == "__main__":
    main()
