"""Triagem externa de Vibrancy sintético no A06 usando o APK controle da Etapa 3."""
import argparse
import base64
import gzip
from hashlib import sha256
import importlib.util
import io
import json
from pathlib import Path
import re
import signal
import subprocess
import sys
import time
from uuid import UUID
from zipfile import ZIP_DEFLATED, ZipFile


ROOT = Path(__file__).resolve().parents[2]
STAGES = ROOT / "Temporario"
ADB = ["adb", "-s", "R9XX901CBAM"]
APK = STAGES / "perf-etapa-03/apks/controle.apk"
EXPECTED_APK = "4e3b27ecced10d5e85d9a4a49996169b5cd3a431602da3d004def1905113313c"
sys.dont_write_bytecode = True
spec = importlib.util.spec_from_file_location("home", STAGES / "perf-etapa-02/medir-home.py")
home = importlib.util.module_from_spec(spec)
spec.loader.exec_module(home)
recentes, old, pkg = home.recentes, home.old, home.PKG


def fixture(corpus):
    archive = io.BytesIO()
    with ZipFile(archive, "w", ZIP_DEFLATED) as target:
        target.writestr("shared_prefs/notes.xml", "<map/>")
        target.writestr("shared_prefs/appearance.xml", '<map><boolean name="workspaceReady" value="true"/>'
                        '<string name="workspaceName">Bench</string></map>')
        for path in sorted(corpus.glob("Nota *.md")):
            number = int(path.stem.split()[1])
            target.writestr(f"files/notes/{UUID(int=number)}.md", path.read_bytes())
    return base64.b64encode(gzip.compress(archive.getvalue(), mtime=0)).decode()


def launch():
    result = old.shell("am", "start", "-W", "-n", old.ACTIVITY)
    if "Status: ok" not in result:
        raise RuntimeError(result)
    return result


def coordinates(node):
    left, top, right, bottom = map(int, re.findall(r"\d+", node["bounds"]))
    return ("tap", str((left + right) // 2), str((top + bottom) // 2))


def tap_node(key, text):
    return coordinates(next(item for item in recentes.ui() if item[key] == text))


def input_event(*args):
    return old.shell("input", *args)


def capture(out, name, action, screenshot=False, duration_ms=3000):
    before = recentes.cool_down()
    if "vsyncRate=60.00 Hz" not in before:
        raise RuntimeError(before)
    home.save(out, name + "-antes.txt", before)
    old.shell("dumpsys", "gfxinfo", pkg, "reset")
    with (out / (name + ".pftrace")).open("wb") as trace:
        with subprocess.Popen(
            [*ADB, "shell", "-T", "perfetto", "--txt", "-c", "-", "-o", "-"],
            stdin=subprocess.PIPE, stdout=trace, stderr=subprocess.PIPE,
        ) as proc:
            try:
                config = recentes.TRACE.replace("duration_ms: 3000", f"duration_ms: {duration_ms}")
                proc.stdin.write(config.encode())
                proc.stdin.close()
                time.sleep(.6)
                result = action()
                if proc.wait(timeout=duration_ms / 1000 + 5) != 0:
                    raise RuntimeError(proc.stderr.read().decode())
            finally:
                if proc.poll() is None:
                    proc.kill()
    recentes.foreground()
    gfx = old.shell("dumpsys", "gfxinfo", pkg, "framestats")
    mem = old.shell("dumpsys", "meminfo", pkg)
    home.save(out, name + "-gfx.txt", gfx)
    home.save(out, name + "-pss.txt", mem)
    try:
        home.save(out, name + "-depois.txt", recentes.device_state())
    except recentes.ThermalLimit as exc:
        home.save(out, name + "-termica-invalida.txt", str(exc))
        raise
    metrics = {"janela": name, "pss_kib": int(re.search(r"TOTAL PSS:\s*(\d+)", mem)[1])}
    if result:
        home.save(out, name + "-acao.txt", result)
        total = re.search(r"TotalTime:\s*(\d+)", result)
        if total:
            metrics["am_total_ms"] = int(total[1])
    try:
        sample = recentes.frame_metrics(gfx)
        metrics.update({key: sample[key] for key in ("frames", "duration_ms", "over_16_7")})
    except AssertionError as exc:
        metrics["sem_amostra_gfx"] = str(exc)
    if screenshot:
        (out / (name + ".png")).write_bytes(old.adb("exec-out", "screencap", "-p"))
    with (out / "medicoes.jsonl").open("a") as stream:
        print(json.dumps(metrics), file=stream)
    print(json.dumps(metrics), flush=True)


def sweep(up, duration):
    return ("swipe", "360", "1300" if up else "580", "360", "580" if up else "1300", str(duration))


def interrupt(_signum, _frame):
    raise KeyboardInterrupt


def verify_large_document(out, label, number):
    point = tap_node("text", f"Nota {number:03d}")
    capture(out, f"{label}-nota-{number}-fria", lambda: input_event(*point),
            screenshot=True, duration_ms=7500)
    # The corpus begins with a unique, visible anchor. Use the accessibility
    # coordinates only to focus the text and keep them out of the timed window.
    body = next(node for node in recentes.ui() if node["content-desc"] == "Corpo da nota")
    left, top, *_ = map(int, re.findall(r"\d+", body["bounds"]))
    input_event("tap", str(left + 20), str(top + 15))
    for region, key in (("inicio", "KEYCODE_MOVE_HOME"), ("fim", "KEYCODE_MOVE_END")):
        input_event("keycombination", "KEYCODE_CTRL_LEFT", key)
        marker = "QvibQuatro"
        stem = f"{label}-nota-{number}-{region}"
        capture(out, stem, lambda: input_event("text", marker), duration_ms=6000)
        edited = next((node["text"] for node in recentes.ui() if marker in node["text"]), "")
        if not edited:
            raise ValueError(f"Marcador de edição ausente do texto acessível: {stem}")
        offset = edited.index(marker)
        remaining = len(edited.rstrip()) - offset - len(marker)
        home.save(out, stem + "-posicao.txt", f"offset={offset}\ncaracteres_restantes={remaining}")
        input_event("keyevent", *["KEYCODE_DEL"] * len(marker))
        if any(marker in node["text"] for node in recentes.ui()):
            raise ValueError(f"O marcador não foi removido: {stem}")
        if region == "inicio" and offset > 64:
            raise ValueError(f"Marcador fora dos primeiros 64 caracteres: {stem}")
        if region == "fim" and remaining > 64:
            raise ValueError(f"Marcador fora dos últimos 64 caracteres: {stem}")
        home.save(out, stem + "-integridade.txt", "Marcador localizado na âncora e removido.")
    input_event("keyevent", "KEYCODE_BACK")
    input_event(*tap_node("text", "Voltar"))
    input_event(*tap_node("text", f"Nota {number:03d}"))
    if any(marker in node["text"] for node in recentes.ui()):
        raise ValueError(f"O marcador continuou no documento após reabrir: {label}-{number}")
    input_event(*tap_node("text", "Voltar"))


def measure_memory(out, size, cycles):
    def sample(label):
        recentes.foreground()
        home.save(out, f"{size}-{label}-pss.txt", old.shell("dumpsys", "meminfo", pkg))
        try:
            home.save(out, f"{size}-{label}-ambiente.txt", recentes.device_state())
        except recentes.ThermalLimit as exc:
            home.save(out, f"{size}-{label}-termica-invalida.txt", str(exc))
            raise

    targets = [tap_node("text", f"Nota {number:03d}") for number in (4, 5)]
    pid = old.shell("pidof", pkg)
    recentes.cool_down()
    sample("home-estavel")
    for cycle in range(1, cycles + 1):
        recentes.cool_down()
        for index in range(10):
            point = targets[index % 2]
            input_event(*point)
            time.sleep(1.5 if index % 2 == 0 else 4.5)
            nodes = recentes.ui()
            assert any(node["text"] == f"Nota {4 + index % 2:03d}" for node in nodes)
            input_event(*coordinates(next(node for node in nodes if node["text"] == "Voltar")))
            time.sleep(.35)
        assert [tap_node("text", f"Nota {number:03d}") for number in (4, 5)] == targets
        assert old.shell("pidof", pkg) == pid
        sample(f"ciclo-{cycle}-imediato")
        time.sleep(30 if cycle == cycles else 10)
        sample(f"ciclo-{cycle}-repouso")


def run_mode(out, mode, corpus, sizes, first_round, rounds, scope):
    recentes.verify_apk(APK)
    if recentes.audit_path():
        raise RuntimeError("Já existe uma instalação do pacote sintético")
    real = old.shell("pm", "path", old.REAL)
    digest = sha256(APK.read_bytes()).hexdigest()
    if digest != EXPECTED_APK:
        raise RuntimeError(f"APK de outra referência: {digest}")
    home.save(out, "artefatos-do-aparelho.txt", f"{pkg}\n{recentes.REMOTE}")
    home.save(out, "apk-sha256.txt", digest)
    home.save(out, "aparelho.txt", old.shell(
        "getprop ro.build.fingerprint; getprop ro.product.cpu.abilist; "
        "settings get secure default_input_method; settings get global airplane_mode_on"
    ))
    try:
        installed = old.cmd("install", "--streaming", str(APK))
        home.save(out, "instalacao.txt", installed)
        if installed.splitlines()[-1:] != ["Success"]:
            raise RuntimeError(installed)
        path = recentes.audit_path().removeprefix("package:")
        assert old.shell("sha256sum", path).split()[0] == digest
        if mode == "speed":
            assert old.shell("cmd", "package", "compile", "-m", "speed", "-f", pkg) == "Success"
        art = old.shell("pm", "art", "dump", pkg)
        assert mode != "speed" or "[status=speed]" in art
        home.save(out, "art-inicial.txt", art)
        for count in sizes:
            size = corpus / str(count)
            home.reset_fixture(fixture(size), int(size.name))
            launch()
            time.sleep(5)  # Prepara o índice persistido fora das janelas medidas.
            if scope == "memoria":
                measure_memory(out, size.name, rounds)
                continue
            for iteration in range(first_round, first_round + rounds):
                label = f"{size.name}-{iteration}"
                if scope == "edicao":
                    for note in (3, 4, 5):
                        old.shell("am", "force-stop", pkg)
                        launch()
                        time.sleep(3)
                        try:
                            if note == 3:
                                point = tap_node("text", "Nota 003")
                                capture(out, f"{label}-nota-3-fria", lambda: input_event(*point), screenshot=True)
                            else:
                                verify_large_document(out, label, note)
                        except (StopIteration, ValueError) as exc:
                            home.save(out, f"{label}-nota-{note}-inconclusiva.txt",
                                      str(exc) or "Alvo não localizado na interface acessível.")
                    continue
                old.shell("am", "force-stop", pkg)
                capture(out, label + "-home-fria", launch, screenshot=iteration == 1)
                pid = old.shell("pidof", pkg)
                input_event("keyevent", "KEYCODE_HOME")
                capture(out, label + "-home-quente", launch)
                assert old.shell("pidof", pkg) == pid
                if scope == "home":
                    continue

                for note in (1, 2) if iteration % 2 else (2, 1):
                    old.shell("am", "force-stop", pkg)
                    launch()
                    time.sleep(3)
                    point = tap_node("text", f"Nota {note:03d}")
                    for state in ("fria", "quente"):
                        capture(out, f"{label}-nota-{note}-{state}", lambda: input_event(*point),
                                screenshot=iteration == 1 and state == "fria")
                        back = tap_node("text", "Voltar")
                        capture(out, f"{label}-volta-{note}-{state}", lambda: input_event(*back))
                        point = tap_node("text", f"Nota {note:03d}")

                for name, up, duration in (("lenta", True, 900), ("rapida", True, 250),
                                           ("inversao", False, 250)):
                    capture(out, f"{label}-rolagem-{name}", lambda: input_event(*sweep(up, duration)))
            home.save(out, f"{size.name}-art.txt", old.shell("pm", "art", "dump", pkg))
    finally:
        home.wait_device()
        path = recentes.audit_path().removeprefix("package:")
        if path:
            assert old.shell("sha256sum", path).split()[0] == digest
            assert old.cmd("uninstall", pkg) == "Success"
        old.shell("rm", "-f", recentes.REMOTE)
        assert not recentes.audit_path()
        assert old.shell(f"test ! -e {recentes.REMOTE} && echo ausente") == "ausente"
        assert old.shell("pm", "path", old.REAL) == real
        home.save(out, "limpeza.txt", "Pacote de auditoria e XML ausentes. Caminho do pacote real conferido.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("modo", choices=("normal", "speed"))
    parser.add_argument("corpus", type=Path)
    parser.add_argument("saida", type=Path)
    parser.add_argument("--sizes", nargs="+", type=int, default=[200])
    parser.add_argument("--rounds", type=int, default=3)
    parser.add_argument("--first-round", type=int, default=1)
    parser.add_argument("--scope", choices=("navegacao", "home", "edicao", "memoria"),
                        default="navegacao")
    args = parser.parse_args()
    if min(args.rounds, args.first_round) < 1 or not set(args.sizes) <= {25, 200, 1000}:
        parser.error("Informe pelo menos uma rodada e use bibliotecas de 25, 200 ou 1000 notas")
    home.wait_device()
    assert "showing=false" in old.shell("dumpsys window policy | grep -m1 'showing='"), "Tela bloqueada"
    args.saida.mkdir(parents=True, exist_ok=False)
    recentes.RAW = args.saida
    signal.signal(signal.SIGTERM, interrupt)
    run_mode(args.saida, args.modo, args.corpus, args.sizes, args.first_round, args.rounds, args.scope)
