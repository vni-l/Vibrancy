"""Archive a debuggable Lab APK without overwriting different test builds."""
import hashlib
import json
import os
import re
from pathlib import Path
import subprocess
import sys
import zipfile


def archive_path(root, version, digest):
    lab = root / "Lab"
    series = re.match(r"0\.13\.9-b\.([67])-lab\.", version)
    folder = lab / f"Lab-b.{series[1]}" if series else lab
    name = f"Vibrancy-{version}-{digest}.apk"
    # A série começou na raiz. Verificar ambos os locais antes de criar um novo arquivo.
    existing = list(lab.rglob(f"Vibrancy-{version}-*.apk"))
    if any(previous.name != name for previous in existing):
        raise SystemExit("Número Lab já arquivado com outro APK. Avance -PvibrancyLab=N.")
    return existing[0] if existing else folder / name


def main():
    version, code, build, root, tools = sys.argv[1:]
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+(?:(?:-b\.|-rc\.|\.b\.)[1-9][0-9]*)?-lab\.[1-9][0-9]*", version):
        raise SystemExit("Formato de versão Lab inválido.")
    build, root, tools = Path(build), Path(root), Path(tools)
    apk_dir = build / "outputs/apk/lab"
    source = apk_dir / "app-lab.apk"
    metadata = json.loads((apk_dir / "output-metadata.json").read_text(encoding="utf-8"))
    expected_id = "com.local.notedesk.android.lab"
    elements = metadata["elements"]
    if not (metadata["variantName"] == "lab" and metadata["applicationId"] == expected_id
            and len(elements) == 1 and elements[0]["outputFile"] == source.name
            and elements[0]["versionName"] == version and elements[0]["versionCode"] == int(code)):
        raise SystemExit("Metadados do APK Lab não correspondem à configuração.")
    aapt = tools / ("aapt2.exe" if os.name == "nt" else "aapt2")
    badging = subprocess.check_output([aapt, "dump", "badging", source], text=True)
    if "application-debuggable" not in badging:
        raise SystemExit("O APK Lab precisa permitir depuração.")
    apksigner = tools / ("apksigner.bat" if os.name == "nt" else "apksigner")
    subprocess.check_call([apksigner, "verify", source])
    with zipfile.ZipFile(source) as archive:
        if archive.testzip() is not None:
            raise SystemExit("APK Lab corrompido.")
    data = source.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    destination = archive_path(root, version, digest)
    destination.parent.mkdir(parents=True, exist_ok=True)
    try:
        with destination.open("xb") as output:
            output.write(data)
    except FileExistsError:
        if hashlib.sha256(destination.read_bytes()).hexdigest() != digest:
            raise SystemExit(f"Arquivo existente com conteúdo diferente: {destination}")
    print(f"{destination}\nSHA-256 {digest}")


if __name__ == "__main__":
    main()
