#!/usr/bin/env python3
"""Select observed Vibrancy symbols from ART text dumps, excluding lab probes."""
import argparse
import re
from pathlib import Path


SYMBOL = re.compile(r"([HSP]*)(Lcom/vibrancy/android/([\w$-]+);)(.*)")
PROBES = ("Lab", "Audit", "HomeAudit", "EditorAudit")


def collect(path):
    rules = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        match = SYMBOL.fullmatch(line)
        if match is None:
            continue
        flags, owner, name, method = match.groups()
        root = name.split("$", 1)[0]
        if root.startswith(PROBES) or "*" in line:
            continue
        rules.setdefault(owner + method, set()).update(flags)
    return rules


def output(path, rules):
    lines = ["".join(flag for flag in "HSP" if flag in flags) + symbol for symbol, flags in sorted(rules.items())]
    if not lines:
        raise SystemExit("Nenhuma regra própria encontrada. Use um dump textual do Lab D8.")
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"{path.name}: {len(lines)} regras próprias")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dump", type=Path, help="dump textual das jornadas no Lab D8")
    parser.add_argument("out", type=Path, help="caminho de saída do baseline-prof.txt")
    args = parser.parse_args()
    output(args.out, collect(args.dump))
