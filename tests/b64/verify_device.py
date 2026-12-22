"""Read-only audit of isolated A06 outputs. Store the external observed inventory locally."""
import hashlib
import json
import posixpath
import re
import subprocess
import sys
import tarfile
from pathlib import Path
from urllib.parse import unquote

from corpus import ROOT

serial, run, *sizes = sys.argv[1:]
if not re.fullmatch("B64_[0-9]{10}",run):
    raise ValueError(run)
report = ROOT / run
base = "/sdcard/VibLab62/" + run


def read_output(name):
    cmd = ["adb","-s",serial,"exec-out","tar","-C",base+"/"+name,"-cf","-","."]
    data = {}
    texts = {}
    with subprocess.Popen(cmd,stdout=subprocess.PIPE) as proc:
        with tarfile.open(fileobj=proc.stdout,mode="r|") as tar:
            for entry in tar:
                path = entry.name.removeprefix("./")
                if entry.isdir():
                    continue
                if not entry.isfile() or path in data or posixpath.normpath(path)!=path or path.startswith(("/","../")):
                    raise ValueError(path)
                payload = tar.extractfile(entry).read()
                if path.lower().endswith(".md"):
                    texts[path]=payload.decode("utf8")
                data[path] = dict(size=len(payload),sha256=hashlib.sha256(payload).hexdigest())
        proc.stdout.read()
        if proc.wait():
            raise RuntimeError(" ".join(cmd))
    return data,texts


def verify(size,i,fmt):
    expected = json.loads((ROOT/f"{size}.json").read_text())
    output = f"out{size}_{i}{fmt}"
    observed,texts = read_output(output)
    controls = {"attachments/.nomedia"}
    portable = fmt=="Portable"
    if portable:
        # Synthetic titles are unique. Derive names from the immutable original fixture.
        renamed = {p:posixpath.join(posixpath.dirname(p),
                   (ROOT/"corpus"/size/p).read_text(encoding="utf8").splitlines()[0][2:]+".md")
                   for p in expected["dependencies"]}
    else:
        renamed = {}
    def name(p):
        return renamed.get(p,p)
    expected_files = {name(p):v for p,v in expected["files"].items()}
    assert set(observed)-controls == set(expected_files), output
    for path, entry in expected_files.items():
        if not portable or not path.endswith(".md"):
            assert observed[path]==entry, (output,path)
    uses = {}
    for source,edges in expected["dependencies"].items():
        p = name(source)
        text = texts[p]
        refs = re.findall(r"(!?)\[[^\]]*\]\(([^)]+)\)",text)
        uses[p]=[]
        for (image,ref),edge in zip(refs,edges,strict=True):
            dest = posixpath.normpath(posixpath.join(posixpath.dirname(p),unquote(ref)))
            assert dest == name(edge["target"]), (output,p,ref,dest)
            assert bool(image)==dest.endswith(".png")
            if image:
                assert observed[dest]["sha256"]==edge["sha256"]
            uses[p].append(dest)
        if portable:
            original = (ROOT/"corpus"/size/source).read_text(encoding="utf8")
            def strip(s):
                return re.sub(r"\]\([^)]+\)","]()",s)
            assert strip(text)==strip(original)
    result = dict(files=observed,dependencies=uses)
    (report/f"observed-{output}.json").write_text(json.dumps(result,ensure_ascii=False))
    print(output,len(expected_files),len(texts),sum(map(len,uses.values())),flush=True)


for size in sizes:
    assert size in ("25","200","1000","large")
    for fmt in ("Space","Legacy","Portable"):
        for i in range(1,6):
            status=report/f"{size}-{i}-restore{fmt}.txt"
            assert "OK" in status.read_text().splitlines()
            verify(size,i,fmt)
