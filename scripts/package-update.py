"""Validate a signed release-channel APK and archive its R8 outputs before copying it."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import zipfile


PACKAGE_ID = "com.local.notedesk.android"
BETA_CERTIFICATE = "e77fe22d2c0b56f9ccf63eb42a8f6a2ddb07f381d987a5f96b859bbccd49d0b6"


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def run(tool, *args):
    return subprocess.check_output([tool, *args], text=True)


def build_tool(directory, name):
    suffix = {"aapt2": ".exe", "apksigner": ".bat"}[name] if os.name == "nt" else ""
    return directory / (name + suffix)


def verify_profile(sdk, source, mapping, binary_profile, approved_profile):
    profgen = sdk / "cmdline-tools" / "latest" / "bin" / ("profgen.bat" if os.name == "nt" else "profgen")
    require(profgen.is_file(), "O empacotamento requer profgen nas Android SDK Command-line Tools (latest).")
    with tempfile.TemporaryDirectory() as staging:
        profile = Path(staging) / "baseline.prof"
        decoded = Path(staging) / "baseline-decoded.txt"
        profile.write_bytes(binary_profile)
        run(profgen, "dumpProfile", "--profile", profile, "--apk", source, "--map", mapping, "--output", decoded)
        rules = decoded.read_text(encoding="utf-8")
    approved_methods = {
        line.lstrip("HSP") for line in approved_profile.read_text(encoding="utf-8").splitlines()
        if line.lstrip("HSP").startswith("Lcom/vibrancy/android/") and "->" in line
    }
    packaged_rules = {line.lstrip("HSP") for line in rules.splitlines()}
    require(approved_methods & packaged_rules, "Nenhum método do Baseline Profile próprio foi encontrado no APK.")
    return rules


def preserve(source, destination, digest):
    if not destination.exists():
        with tempfile.TemporaryDirectory(dir=destination.parent) as staging:
            copy = Path(staging) / destination.name
            shutil.copyfile(source, copy)
            with copy.open("rb") as apk:
                require(hashlib.file_digest(apk, "sha256").hexdigest() == digest,
                        "O APK de origem mudou durante o empacotamento.")
            try:
                os.link(copy, destination)
            except FileExistsError:
                pass
    with destination.open("rb") as apk:
        require(hashlib.file_digest(apk, "sha256").hexdigest() == digest,
                f"Já existe um APK com conteúdo diferente em {destination}. Use uma nova versão.")


def channel_for(variant, version, root):
    patterns = {
        "beta": r"[0-9]+\.[0-9]+\.[0-9]+-b\.[1-9][0-9]*",
        "rc": r"[0-9]+\.[0-9]+\.[0-9]+-rc\.[1-9][0-9]*",
        "release": r"[0-9]+\.[0-9]+\.[0-9]+",
    }
    require(variant in patterns and re.fullmatch(patterns[variant], version), "A versão não corresponde ao canal.")
    return root / {"beta": "Beta-teste", "rc": "Beta-teste/Rc-estável", "release": "Oficial-release"}[variant]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("variant", choices=["beta", "rc", "release"])
    parser.add_argument("version")
    parser.add_argument("code", type=int)
    parser.add_argument("build", type=Path)
    parser.add_argument("root", type=Path)
    parser.add_argument("tools", type=Path)
    args = parser.parse_args()

    preview = args.variant in ("beta", "rc")
    channel = channel_for(args.variant, args.version, args.root)
    output = args.build / "outputs"
    apk_dir = output / "apk" / args.variant
    source = apk_dir / f"app-{args.variant}.apk"
    require(source.is_file(), f"O APK assinado da variante {args.variant} está ausente.")
    metadata = json.loads((apk_dir / "output-metadata.json").read_text(encoding="utf-8"))
    elements = metadata["elements"]
    require(metadata["variantName"] == args.variant and metadata["applicationId"] == PACKAGE_ID
            and len(elements) == 1 and elements[0]["outputFile"] == source.name
            and elements[0]["versionCode"] == args.code and elements[0]["versionName"] == args.version,
            "Metadados do AGP incompatíveis com a variante de distribuição.")

    aapt = build_tool(args.tools, "aapt2")
    badging = run(aapt, "dump", "badging", source)
    identity = f"package: name='{PACKAGE_ID}' versionCode='{args.code}' versionName='{args.version}'"
    require(badging.startswith(identity + " "), "Pacote, versionCode ou versionName inesperado.")
    require("application-debuggable" not in badging, "APK depurável rejeitado.")
    manifest = run(aapt, "dump", "xmltree", source, "--file", "AndroidManifest.xml")
    require(not re.search(r"(?m)^\s*E: profileable\b", manifest), "Manifesto exclusivo do Lab rejeitado.")

    signature = run(build_tool(args.tools, "apksigner"), "verify", "--verbose", "--print-certs", source)
    signers = re.findall(r"(?m)^Signer #\d+ certificate SHA-256 digest: ([a-f0-9]{64})$", signature)
    require(len(signers) == 1, "O APK precisa ter exatamente um certificado de assinatura.")
    if preview:
        require(signers[0] == BETA_CERTIFICATE, "Certificado incompatível com as instalações Beta existentes.")
    else:
        require(signers[0] != BETA_CERTIFICATE and "CN=Android Debug" not in signature,
                "Certificado de desenvolvimento rejeitado pelo canal Oficial.")

    mappings = output / "mapping" / args.variant
    mapping = mappings / "mapping.txt"
    require(mapping.is_file() and (mappings / "configuration.txt").is_file(),
            "Saídas de mapeamento e configuração do R8 ausentes.")
    require((mappings / "resources.txt").is_file(), "Relatório do Resource Shrinking ausente.")
    with mapping.open(encoding="utf-8") as rules:
        require(rules.readline().strip() == "# compiler: R8", "Mapeamento do R8 inválido.")
    configuration = (mappings / "configuration.txt").read_text(encoding="utf-8")
    require(not re.search(r"(?m)^\s*-dont(?:shrink|optimize|obfuscate)\s*$", configuration),
            "A configuração do R8 desativa alguma das otimizações exigidas.")
    with zipfile.ZipFile(source) as apk:
        require(apk.testzip() is None, "Integridade ZIP do APK comprometida.")
        require(b"~~R8" in apk.read("classes.dex"), "Marcador do R8 ausente no DEX.")
        for name, magic in (("baseline.prof", b"pro\0"), ("baseline.profm", b"prm\0")):
            entry = f"assets/dexopt/{name}"
            require(entry in apk.namelist() and apk.getinfo(entry).file_size > 4,
                    f"Perfil ausente ou vazio: {name}")
            with apk.open(entry) as profile:
                require(profile.read(4) == magic, f"Perfil inválido: {name}")
        binary_profile = apk.read("assets/dexopt/baseline.prof")
    profile_source = args.root / "app" / "src" / "productionProfiles" / "baseline-prof.txt"
    decoded_profile = verify_profile(args.tools.parents[1], source, mapping, binary_profile, profile_source)

    with source.open("rb") as apk:
        digest = hashlib.file_digest(apk, "sha256").hexdigest()
    filename = f"Vibrancy-{args.version}.apk"
    channel.mkdir(parents=True, exist_ok=True)
    artifact = channel / filename
    if artifact.exists():
        preserve(source, artifact, digest)

    archive = args.root / "Artefatos-build" / args.version / args.variant / digest
    archive.mkdir(parents=True, exist_ok=True)
    for entry in mappings.iterdir():
        if entry.is_file():
            shutil.copyfile(entry, archive / entry.name)
    (archive / "assinatura.txt").write_text(signature, encoding="utf-8")
    (archive / "badging.txt").write_text(badging, encoding="utf-8")
    (archive / "manifesto-apk.txt").write_text(manifest, encoding="utf-8")
    (archive / "perfil-decodificado.txt").write_text(decoded_profile, encoding="utf-8")
    (archive / "SHA256SUMS").write_text(f"{digest}  {filename}\n", encoding="utf-8")

    preserve(source, artifact, digest)
    print(f"{artifact}\nSHA-256 {digest}\n{archive / 'mapping.txt'}")


if __name__ == "__main__":
    main()
