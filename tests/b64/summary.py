"""Pool only explicitly named runs from the same APK. Values in raw.csv remain unscaled."""
import csv
import math
import re
import statistics
import sys
from collections import defaultdict
from pathlib import Path

root = Path("Temporario/b64/etapa1")
groups = defaultdict(list)
seen = set()
raw = []
hashes = set()
for run in sys.argv[1:]:
    assert re.fullmatch("B64_[0-9]{10}",run)
    src = root/run
    hashes.add((src/"reference.txt").read_text().splitlines()[0])
    for file in sorted(src.glob("*.txt")):
        if file.name == "reference.txt":
            continue
        lines = file.read_text().splitlines()
        ok = "OK" in lines
        if not ok:
            print("Execução incompleta", file)
        for line in lines:
            if not re.fullmatch(r"(25|200|1000|large),\d+,\d+,[a-zA-Z0-9.]+,\d+",line):
                continue
            size, iteration, index, metric, value = line.split(",")
            warm = (metric.startswith(("E03.","E04.","E05.","E06.")) or metric=="E08.pssKb") and index=="0"
            unit = "KiB" if "pssKb" in metric else "B" if metric.endswith(".size") else "ns"
            raw.append([run,file.name,size,iteration,index,metric,value,unit,warm,ok])
            if warm or not ok:
                continue
            key = (size,iteration,index,metric)
            assert key not in seen, key
            seen.add(key)
            groups[size,metric,unit].append(int(value))

assert len(hashes)==1
with (root/"raw.csv").open("w",newline="") as f:
    writer = csv.writer(f)
    writer.writerow(["run","source","size","round","sample","metric","value","unit","warmup","complete"])
    writer.writerows(raw)
with (root/"summary.csv").open("w",newline="") as f:
    writer = csv.writer(f)
    writer.writerow(["size","metric","unit","n","median","p95","min","max","MAD","minimum_met"])
    for (size,metric,unit),values in sorted(groups.items()):
        x = sorted(v/(1e6 if unit=="ns" else 1) for v in values)
        n = len(x)
        med = statistics.median(x)
        mad = statistics.median(abs(v-med) for v in x)
        short = metric.startswith(("E03.","E04.","E05.","E06.")) or metric=="E08.pssKb"
        writer.writerow([size,metric,"ms" if unit=="ns" else unit,n,round(med,3),
                         round(x[math.ceil(.95*n)-1],3) if n>=20 else "",
                         round(min(x),3),round(max(x),3),round(mad,3),n>=(20 if short else 5)])
print(hashes.pop(), len(raw), "linhas",len(groups),"grupos")
