"""Run on a disposable emulator with the debug app ID com.vibrancy.synthetic.library.ui.

Install a copy of the build with that applicationId, then run each of
expansion, note, folder, and recent as the first argument. For example,
python3 tests/library_ui.py expansion adb -s emulator-5554
"""

import io
import re
import struct
import subprocess
import sys
import tarfile
import time
import xml.etree.ElementTree as ET
from contextlib import contextmanager
from uuid import UUID


PACKAGE = "com.vibrancy.synthetic.library.ui"
FOLDER, EMPTY, KEEP, DELETE = (UUID(int=i) for i in range(1, 5))
KEEP_MARKDOWN = b"# Nota preservada\n\nConteudo da nota.\n"
DELETE_MARKDOWN = b"# Nota removivel\n\nConteudo da outra nota.\n"


def adb(*args, data=None):
    return subprocess.run(sys.argv[2:] + list(args), input=data, stdout=subprocess.PIPE,
                          check=True, timeout=30).stdout


def seed():
    adb("shell", "am", "force-stop", PACKAGE)
    files = {
        "shared_prefs/appearance.xml": '<map><boolean name="workspaceReady" value="true"/>'
                                      '<string name="workspaceName">Teste Biblioteca</string></map>',
        "files/library.properties": f"version=1\nfolder.{FOLDER}=Pasta de teste\n"
                                    f"folder.{EMPTY}=Pasta vazia\nnote.{KEEP}={FOLDER}\n",
        f"files/notes/{KEEP}.md": KEEP_MARKDOWN.decode(),
        f"files/notes/{DELETE}.md": DELETE_MARKDOWN.decode(),
    }
    archive = io.BytesIO()
    with tarfile.open(fileobj=archive, mode="w") as tar:
        for path, content in files.items():
            contents = content.encode()
            member = tarfile.TarInfo(path)
            member.size = len(contents)
            member.mtime = int(time.time())
            tar.addfile(member, io.BytesIO(contents))
    adb("exec-in", "run-as", PACKAGE, "tar", "xf", "-", data=archive.getvalue())
    adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/com.vibrancy.android.MainActivity")


def nodes():
    raw = adb("exec-out", "uiautomator", "dump", "/dev/tty")
    end = raw.index(b"</hierarchy>") + len(b"</hierarchy>")
    return list(ET.fromstring(raw[:end]).iter("node"))


def wait_for(*visible, absent=()):
    for _ in range(8):
        labels = {node.get(key): node for node in nodes() for key in ("text", "content-desc") if node.get(key)}
        if all(label in labels for label in visible) and not any(label in labels for label in absent):
            return labels
    raise AssertionError(f"Expected {visible}; absent {absent}; found {list(labels)}")


def bounds(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds"))))


def touch(label, *, hold=False):
    touch_bounds(bounds(wait_for(label)[label]), hold=hold)


def touch_bounds(box, *, hold=False):
    left, top, right, bottom = box
    x, y = str((left + right) // 2), str((top + bottom) // 2)
    if hold:
        adb("shell", "input", "swipe", x, y, x, y, "750")
    else:
        adb("shell", "input", "tap", x, y)


def read_file(path):
    return adb("exec-out", "run-as", PACKAGE, "cat", f"files/{path}")


def screen_column(x):
    raw = adb("exec-out", "screencap")
    width, height, pixel_format = struct.unpack_from("<III", raw)
    assert pixel_format in (1, 2), f"Unexpected screenshot pixel format {pixel_format}"
    start = len(raw) - (width * height * 4) + x * 4
    stride = width * 4
    return [raw[offset:offset + 3] for offset in range(start, len(raw), stride)]


@contextmanager
def slow_animations():
    key = ("global", "animator_duration_scale")
    scale = adb("shell", "settings", "get", *key).decode().strip()
    try:
        adb("shell", "settings", "put", *key, "10")
        yield
    finally:
        if scale == "null":
            adb("shell", "settings", "delete", *key)
        else:
            adb("shell", "settings", "put", *key, scale)


def verify_animation(folder, next_folder):
    x = (next_folder[0] + next_folder[2]) // 2
    before = screen_column(x)
    color = before[(next_folder[1] + next_folder[3]) // 2]

    def position(column):
        return column.index(color, next_folder[1])

    touch_bounds(folder)
    intermediate = [position(screen_column(x)) for _ in range(5)]
    time.sleep(2.5)
    start, end = position(before), position(screen_column(x))
    assert any(start < y < end for y in intermediate), (start, intermediate, end)
    print("OK: deslocamento gradual ao abrir a pasta", flush=True)


def verify_expansion(folder):
    expanded = wait_for("Nota preservada", "Pasta vazia")
    assert folder[3] <= bounds(expanded["Nota preservada"])[1] < bounds(expanded["Pasta vazia"])[1]
    touch("Pasta vazia")
    wait_for("Nenhuma nota nesta pasta.", absent=("Nota preservada",))
    touch("Pasta vazia")
    wait_for("Pasta vazia", absent=("Nenhuma nota nesta pasta.",))
    print("OK: abrir, trocar e recolher pastas", flush=True)


def verify_note_actions():
    touch("Nota removivel", hold=True)
    wait_for("Mover para pasta", "Pasta de teste", "Sem pasta", "Apagar nota")
    touch("Pasta de teste")
    wait_for("Nota removivel", "Nota preservada")
    assert f"note.{DELETE}={FOLDER}".encode() in read_file("library.properties")
    touch("Nota removivel", hold=True)
    touch("Sem pasta")
    wait_for("Nota removivel", absent=("Mover para pasta",))
    assert f"note.{DELETE}=".encode() not in read_file("library.properties")
    touch("Nota removivel", hold=True)
    touch("Apagar nota")
    wait_for("Apagar nota?")
    touch("Cancelar")
    assert read_file(f"notes/{DELETE}.md") == DELETE_MARKDOWN
    touch("Nota removivel", hold=True)
    touch("Apagar nota")
    touch("Apagar")
    wait_for("Nota preservada", absent=("Nota removivel", "Apagar nota?"))
    adb("shell", "run-as", PACKAGE, "test", "!", "-e", f"files/notes/{DELETE}.md")
    assert read_file(f"notes/{KEEP}.md") == KEEP_MARKDOWN
    print("OK: mover, deixar Sem pasta e apagar nota com confirmação", flush=True)


def verify_folder_deletion():
    touch("Pasta de teste")
    touch("Pasta de teste", hold=True)
    wait_for("Excluir pasta", absent=("Excluir pasta?",))
    touch("Excluir pasta")
    wait_for("Excluir pasta?", "As notas de “Pasta de teste” ficarão em Sem pasta.")
    touch("Cancelar")
    wait_for("Pasta de teste", "Nota preservada")
    assert f"note.{KEEP}={FOLDER}".encode() in read_file("library.properties")
    touch("Pasta de teste", hold=True)
    touch("Excluir pasta")
    touch("Excluir pasta")
    wait_for("Sem pasta", "Nota preservada", absent=("Pasta de teste",))
    library = read_file("library.properties")
    assert f"folder.{FOLDER}=".encode() not in library
    assert f"note.{KEEP}=".encode() not in library
    assert read_file(f"notes/{KEEP}.md") == KEEP_MARKDOWN
    print("OK: confirmação da pasta e preservação da nota", flush=True)


def verify_recent_confirmation():
    touch("Nota preservada", hold=True)
    touch("Apagar nota")
    wait_for("Apagar nota?")
    touch("Cancelar")
    wait_for("Nota preservada", absent=("Apagar nota?",))
    assert read_file(f"notes/{KEEP}.md") == KEEP_MARKDOWN
    print("OK: confirmação de Recentes preservada", flush=True)


def check_expansion():
    # Apply the scale before the Compose window starts and let pager motion finish before sampling.
    with slow_animations():
        seed()
        touch("Biblioteca")
        time.sleep(5)
        closed = wait_for("Pasta de teste", "Pasta vazia")
        folder = bounds(closed["Pasta de teste"])
        verify_animation(folder, bounds(closed["Pasta vazia"]))
    verify_expansion(folder)


if __name__ == "__main__":
    checks = {"expansion": check_expansion, "note": verify_note_actions,
              "folder": verify_folder_deletion, "recent": verify_recent_confirmation}
    if len(sys.argv) < 3 or sys.argv[1] not in checks:
        raise SystemExit(f"Usage: {sys.argv[0]} {{{','.join(checks)}}} <ADB command>")
    check = sys.argv[1]
    if check != "expansion":
        seed()
        if check != "recent":
            touch("Biblioteca")
    checks[check]()
