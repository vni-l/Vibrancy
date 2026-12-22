"""Only for the local JVM doubles. One connection per synthetic cache."""
import sqlite3, sys, base64
from pathlib import Path
path = Path(sys.argv[1]).resolve()
assert path.is_relative_to(Path("Temporario/b64/etapa3").resolve())
db = sqlite3.connect(path, isolation_level=None)
def decode(s):
    if s == '-': return None
    if s.startswith('i'): return int(s[1:])
    b = base64.b64decode(s[1:])
    return b if s.startswith('b') else b.decode()
for line in sys.stdin:
    sql,*args = map(decode,line.rstrip('\n').split('\t'))
    for row in db.execute(sql,args):
        print('\t'.join('-' if v is None else base64.b64encode(str(v).encode()).decode() for v in row))
    print('.',flush=True)
