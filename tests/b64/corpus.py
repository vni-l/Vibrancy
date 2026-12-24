"""Synthetic fixtures and independent reader for the A06. No app code required."""
import hashlib
import json
import posixpath
import random
import re
import struct
import sys
import uuid
import zlib
from pathlib import Path
from urllib.parse import unquote

SEED = 6401
ROOT = Path("Temporario/b64/etapa1")


def digest(data):
    return hashlib.sha256(data).hexdigest()


def png(seed, w=192, h=128):
    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))
    rng = random.Random(seed)
    pixels = b"".join(b"\0" + rng.randbytes(3*w) for _ in range(h))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(pixels, 0)) + chunk(b"IEND", b""))


def inventory(root):
    files = {}
    for f in sorted(root.rglob("*")):
        if f.is_file():
            data = f.read_bytes()
            files[f.relative_to(root).as_posix()] = dict(size=len(data), sha256=digest(data))
    return files


def generate(name, n, large=False):
    root = ROOT / "corpus" / name
    root.mkdir(parents=True, exist_ok=False)
    rng = random.Random(SEED)
    ids = [str(uuid.UUID(int=rng.getrandbits(128), version=4)) for _ in range(n)]
    notes = ["".join(f"d{j}/" for j in range(i % 6)) + key + ".md" for i, key in enumerate(ids)]
    images = [f"attachments/p{i}.png" for i in range(n//5)]
    (root / "attachments").mkdir()
    for i, path in enumerate(images):
        (root / path).write_bytes(png(SEED+i, 2048, 1536) if large else png(SEED+i))
    edges = {}
    for i, path in enumerate(notes):
        links = [images[(i+j) % len(images)] for j in range(3)] + [notes[(i+j) % n] for j in (1, 2)]
        lines = [f"# Nota {i:04d}", "", "Referências sintéticas"]
        for j, target in enumerate(links):
            ref = posixpath.relpath(target, posixpath.dirname(path) or ".")
            lines.append(("!" if j < 3 else "") + f"[alvo {j}]({ref})")
        (root / path).parent.mkdir(exist_ok=True, parents=True)
        (root / path).write_text("\n\n".join(lines) + "\n", encoding="utf8")
        edges[path] = links
    files = inventory(root)
    data = dict(seed=SEED, notes=n, images=len(images), occurrences=3*n, move=notes[0],
                total=sum(v["size"] for v in files.values()), largest=max(v["size"] for v in files.values()),
                files=files, dependencies={path: [dict(ordinal=j+1, target=t, sha256=files[t]["sha256"])
                                          for j,t in enumerate(links)] for path,links in edges.items()})
    (ROOT / f"{name}.json").write_text(json.dumps(data, indent=2))
    verify(name, root)


def verify(name, root):
    data = json.loads((ROOT / f"{name}.json").read_text())
    observed = inventory(root)
    observed.pop("attachments/.nomedia", None)
    assert observed == data["files"], "conteúdo ou caminhos divergentes"
    count = 0
    for path, expected in data["dependencies"].items():
        refs = re.findall(r"!?\[[^\]]*\]\(([^)]+)\)", (root / path).read_text(encoding="utf8"))
        for ref, entry in zip(refs, expected, strict=True):
            target = posixpath.normpath(posixpath.join(posixpath.dirname(path), unquote(ref)))
            assert target == entry["target"] and observed[target]["sha256"] == entry["sha256"]
            count += 1
    print(name, len(observed), data["total"], data["largest"], count, data["move"], flush=True)


if __name__ == "__main__":
    if len(sys.argv) > 1:
        verify(sys.argv[1], Path(sys.argv[2]))
    else:
        for size in (25, 200, 1000):
            generate(str(size), size)
        generate("large", 25, True)
        extra = ROOT / "input"
        extra.mkdir()
        for i in range(21):
            (extra / f"{i}.png").write_bytes(png(2*SEED+i))
        (ROOT / "input.json").write_text(json.dumps(inventory(extra), indent=2))
        bad = ROOT / "adversarial"
        (bad / "child").mkdir(parents=True)
        (bad / "child/livre.md").write_text("![fora](../../attachments/p.png)\n")
        for case, value in [("broken", "{"), ("future", '{"format":2}'), ("unknown", "x")]:
            d = bad / case / ".vibrancy"
            d.mkdir(parents=True)
            (d / ("other" if case == "unknown" else "space.json")).write_text(value)
        (ROOT / "adversarial.json").write_text(json.dumps(inventory(bad), indent=2))
