"""Run from the project after checking device, isolation, exclusive SAF grant and lab version."""
from pathlib import Path
import os
import subprocess
import sys
import time

root = Path("Temporario/b64/etapa1")
expected = os.environ.get("LAB_SHA256", "910993d8a90c7b15c25ec1647ca07aa3c451269369db919d84cfe8818c561fc0")
pkg = "com.local.notedesk.android.lab"
base = "B64_" + str(int(time.time()))
dest = "/sdcard/VibLab62/" + base
out = root / base
out.mkdir()


def adb(*args):
    start = time.monotonic()
    r = subprocess.run(["adb", "-s", sys.argv[1], *args], stdout=subprocess.PIPE,
                       stderr=subprocess.STDOUT, text=True)
    with (out/"commands.log").open("a") as f:
        print(time.strftime("%FT%T"), r.returncode, round(time.monotonic()-start,3), *args, file=f)
    if r.returncode:
        raise RuntimeError(r.stdout[:500])
    return r.stdout.strip()


def condition():
    state = adb("shell", "dumpsys battery | grep -E '^  (level|temperature):' | head -2; "
                "df -k /sdcard | tail -1; cat /proc/loadavg")
    with (out/"conditions.log").open("a") as f:
        print(time.strftime("%FT%T"), state, file=f)


def run(size, i, mode):
    print(base, size, i, mode, time.strftime("%T"), flush=True)
    condition()
    if adb("shell", "pidof "+pkg+" || true"):
        time.sleep(1)
        if adb("shell", "pidof "+pkg+" || true"):
            raise RuntimeError("Lab ocupada")
    raw = adb("shell", "am", "instrument", "-w", "-e", "base", base, "-e", "size", size,
              "-e", "round", str(i), "-e", "mode", mode, "com.vibrancy.test.b64/.Baseline")
    (out/f"{size}-{i}-{mode}.txt").write_text(raw)
    if "OK" not in raw.splitlines():
        raise RuntimeError(raw[-1600:])


if __name__ == "__main__":
    sha = adb("shell", f'sha256sum $(pm path {pkg} | cut -d: -f2) | cut -d" " -f1')
    if not sha or sha != expected:
        raise RuntimeError("SHA-256 inesperado")
    assert adb("shell", "getprop ro.product.model") == "SM-A065M"
    (out/"reference.txt").write_text(sha+"\n"+adb("shell", "getprop ro.build.version.sdk"))
    if adb("shell",f"run-as {pkg} cat shared_prefs/storage.xml | grep -c 'primary%3AVibLab62</string>'")!="1":
        raise RuntimeError("Conferir a pasta Lab isolada")
    adb("shell","mkdir",dest)
    adb("shell","touch",dest+"/.nomedia")
    adb("push",str(root/"input"),dest+"/input")
    if "--full" not in sys.argv[2:]:
        adb("push",str(root/"corpus/25"),dest+"/25_1")
        for mode in ("rebuild","cold","export"):
            run("25",1,mode)
        condition()
        sys.exit(0)
    sizes = ["25","200","1000","large"]
    for size in sizes:
        assert size in sizes
        adb("push",str(root/"corpus"/size),dest+"/"+size+"_0")
        run(size,0,"short")
        for i in range(1,6):
            adb("push",str(root/"corpus"/size),dest+"/"+size+"_"+str(i))
            run(size,i,"rebuild")
            run(size,i,"cold")
        condition()
    for size in sizes:
        for i in range(1,6):
            run(size,i,"export")
        run(size,1,"move")
        for fmt in ["Space","Legacy","Portable"]:
            for i in range(1,6):
                adb("shell","mkdir",dest+"/out"+size+"_"+str(i)+fmt)
                run(size,i,"restore"+fmt)
        condition()
