import json, shutil, sqlite3, subprocess, sys, tempfile
from pathlib import Path
from corpus import ROOT, inventory

for n in sys.argv[2:] or ['25','200','1000']:
    d=Path(tempfile.mkdtemp(dir='Temporario/b64/etapa3',prefix='case-'+n+'-'))
    print(d,flush=True)
    src=d/'volume/A'
    shutil.copytree(ROOT/'corpus'/n,src)
    (src/'.vibrancy').mkdir()
    (src/'.vibrancy/space.json').write_text('{"format":1,"spaceId":"00000000-0000-4000-8000-000000000001","attachments":"attachments"}')
    before=inventory(src)
    manifest=json.loads((ROOT/(n+'.json')).read_text())
    assert manifest['files']=={p:v for p,v in before.items() if not p.startswith('.vibrancy/')}
    (d/'before.json').write_text(json.dumps(before))
    for name in 'AB':
        private=d/(name+'-private')
        (private/'cache').mkdir(parents=True)
        for f in ['pending-note','replace','move','bindings']:
            (private/f).write_bytes(b'sentinel')
    def run(name):
        subprocess.run(['/usr/bin/time','-f','JVM RSS %M KiB elapsed %e','java','-cp',sys.argv[1],'Catalog',str(d),name,n],check=True)
    def verify(dbpath):
        db=sqlite3.connect(dbpath)
        assert db.execute('pragma user_version').fetchone()==(5,)
        assert db.execute('pragma integrity_check').fetchone()==('ok',)
        out={}
        for path,rev,start,stop,a,b,literal,target in db.execute('select path,revision,start,stop,a,b,literal,target from notes join edges on id=source order by path,start'):
            assert rev==before[path]['sha256']
            text=(src/path).read_text()
            assert text[a:b]==literal and start<=a<b<=stop
            out.setdefault(path,[]).append(target)
        assert out=={p:[r['target'] for r in rows] for p,rows in manifest['dependencies'].items()}
        assert dict(db.execute('select path,digest from assets'))=={p:v['sha256'] for p,v in before.items() if p.endswith('.png')}
        db.close()
        return out
    run('A')
    db,=(d/'A-private/cache').glob('*.db')
    original=verify(db)
    db.rename(d/'original.db')
    assert not db.exists()
    run('A')
    assert verify(db)==original and inventory(src)==before
    shutil.copytree(src,d/'volume/B')
    assert inventory(d/'volume/B')==before
    run('B')
    assert verify(d/'copy.db')==original
    assert not (d/'B-private/cache'/db.name).exists()
    db.rename(d/'rebuilt.db')
    with sqlite3.connect(db) as prev:
        prev.execute("""CREATE TABLE notes (id TEXT PRIMARY KEY, title TEXT NOT NULL, updated INTEGER NOT NULL,
            created INTEGER, revision TEXT NOT NULL, size INTEGER NOT NULL, modified INTEGER NOT NULL,
            dateModified INTEGER, high INTEGER NOT NULL, low INTEGER NOT NULL, preview BLOB NOT NULL)""")
        prev.execute("CREATE INDEX recent ON notes(updated DESC, high, low)")
        prev.execute("insert into notes values('obsolete','obsolete',0,null,'obsolete',0,0,null,0,0,x'00')")
        prev.execute('pragma user_version=4')
    prev.close()
    run('A')
    assert verify(db)==original and inventory(src)==before
    for p in d.glob('*-private/*'):
        if p.is_file() and not p.name.startswith('pending-note-'): assert p.read_bytes()==b'sentinel'
    (d/'edges.json').write_text(json.dumps(original))
    print('PASS independent',n,len(original)*5,flush=True)
