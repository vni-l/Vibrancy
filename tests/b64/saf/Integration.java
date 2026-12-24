import android.content.Context;
import android.net.Uri;
import com.vibrancy.android.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

public class Integration {
    static Context ctx;
    static Path volume;
    static int checks;
    static void check(boolean ok) {
        if (!ok) throw new AssertionError("check "+(checks+1));
        checks++;
    }
    interface Action { void run() throws Exception; }
    static String denied(Action action) throws Exception {
        try { action.run(); } catch (IOException e) { checks++; return e.getMessage(); }
        throw new AssertionError("expected refusal "+(checks+1));
    }
    static TreeStorage open(String path,String child) {
        TreeStorage t = new TreeStorage(ctx,Uri.parse("primary:"+path),null).authorize(3,child);
        t.refresh();
        t.rememberSpace(ctx.getSharedPreferences("storage",0).edit()).commit();
        return t;
    }
    static void copy(Path from,Path to) throws Exception {
        try(var paths=Files.walk(from)) {
            for(Path p:paths.toList()) Files.copy(p,to.resolve(from.relativize(p)));
        }
    }
    static void batchImport(Path dir) throws Exception {
        var source=new TreeStorage(ctx,Uri.parse("primary:sandbox"),null,true).authorize(3,"Batch");
        source.refresh();
        for (int i=0;i<7;i++)
            source.save(new Note(UUID.randomUUID(),"N"+i,"Conteúdo "+i,0,null,null,"",null));
        source.addFile("Livre.md","Texto".getBytes(),null);
        var store=new NoteStore(dir);
        store.setTree$app(source);
        var zip=dir.resolve("Batch.me");
        NoteArchiveKt.prepareArchive(zip,store,dir,"lab2",CollectionFormat.Space);
        var plan=CollectionZipKt.inspectZip(zip,Map.of(),(i,j)->kotlin.Unit.INSTANCE);
        var dest=new TreeStorage(ctx,Uri.parse("primary:sandbox"),null,true).authorize(3,"RestoredBatch");
        var root=volume.resolve("sandbox/RestoredBatch");
        var resolver=ctx.getContentResolver();
        resolver.outputFailure=new IOException("interrupted batch");
        denied(()->CollectionZipKt.importSpace(dest,zip,plan,()->kotlin.Unit.INSTANCE));
        resolver.outputFailure=null;
        dest.requireSettled();
        try(var children=Files.list(root)) {
            check(children.noneMatch(p->p.toString().endsWith(".tmp")));
        }
        CollectionZipKt.importSpace(dest,zip,plan,()->kotlin.Unit.INSTANCE);
        check(dest.inventory().size()==8);
        for(int i=0;i<7;i++) {
            var id=source.getIds().get("N"+i+".md");
            check(dest.read(id).getBody().equals("Conteúdo "+i));
        }
        var ids=dest.getIds();
        var first=dest.lookup("N0.md");
        Files.writeString(root.resolve("Livre.md"),"novo texto");
        dest.refresh();
        check(dest.getIds()==ids && dest.lookup("N0.md")==first);
        check(dest.read(ids.get("Livre.md")).getBody().equals("novo texto"));
        Files.move(root.resolve("Livre.md"),root.resolve("Nova.md"));
        dest.refresh();
        check(!dest.getIds().containsKey("Livre.md") && dest.getIds().containsKey("Nova.md"));
        Files.writeString(root.resolve("N0.md"),"externo");
        dest.refresh();
        check(dest.getIdentityWarning()!=null && !dest.getIds().containsKey("N0.md"));
        // Simule a queda do processo com os dois registros auxiliares pendentes.
        for(int i=1;i<=2;i++) {
            var log=new Properties();
            log.setProperty("parent","primary:sandbox/RestoredBatch");
            log.setProperty("name","Pendente"+i+".md");
            log.setProperty("temp","pendente"+i+".tmp");
            log.setProperty("backup","pendente"+i+".bak");
            log.setProperty("old","");
            Files.createFile(root.resolve(log.getProperty("temp")));
            try(var out=Files.newOutputStream(dir.resolve("private/import-"+i+"-"+dest.getScope()))) {
                log.store(out,null);
            }
        }
        denied(dest::requireSettled);
        dest.refresh();
        dest.requireSettled();
        check(Files.notExists(root.resolve("pendente1.tmp")) && Files.notExists(root.resolve("pendente2.tmp")));
    }

    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory(Path.of(args[0]),"saf-");
        volume=Files.createDirectory(dir.resolve("volume"));
        ctx=new Context(Files.createDirectory(dir.resolve("private")),volume);
        var resolver=ctx.getContentResolver();
        var parent=Files.createDirectory(volume.resolve("parent"));
        Files.createDirectory(volume.resolve("sandbox"));
        batchImport(dir);
        var physical=new TreeStorage(ctx,Uri.parse("primary:sandbox"),null,true).authorize(3,"Physical");
        physical.refresh();
        String yaml="---\r\nx: 1\r\n---\r\n# Cabeçalho\r\nTexto?";
        var created=physical.save(new Note(UUID.randomUUID()," Ideias ",yaml,0,null,null,"",null));
        var root=volume.resolve("sandbox/Physical");
        check(Files.readString(root.resolve("Ideias.md")).equals(yaml));
        denied(()->physical.save(new Note(UUID.randomUUID(),"IDEIAS","",0,null,null,"",null)));
        physical.addFile("Entrada.md","[[Ideias#x|oi]]".getBytes(),null);
        physical.refresh();
        var renamed=physical.save(created.copy(created.getId(),"Futuro",yaml,created.getUpdatedAt(),
            created.getRevision(),created.getCreatedAt(),"",null,"Ideias.md"));
        check(renamed.getUpdatedAt()==created.getUpdatedAt());
        check(Files.readString(root.resolve("Entrada.md")).equals("[[./Futuro.md#x|oi]]"));
        check(Files.readString(root.resolve("Futuro.md")).equals(yaml));
        check(physical.read(created.getId()).getTitle().equals("Futuro"));
        var archiveStore=new NoteStore(dir);
        archiveStore.setTree$app(physical);
        var one=dir.resolve("Futuro.zip");
        check(!NoteArchiveKt.exportPage(one,archiveStore,dir,renamed).getPartial());
        try(var zip=new ZipFile(one.toFile())) { check(zip.size()==1 && zip.getEntry("Futuro.md")!=null); }
        physical.relocate("Futuro.md","futuro.md",NoteHeaderKt.header(renamed));
        check(physical.read(created.getId()).getTitle().equals("futuro"));
        var currentHeader=NoteHeaderKt.header(physical.read(created.getId()));
        resolver.outputFailure=new IOException("interromper reescrita");
        denied(()->physical.relocate("futuro.md","Depois.md",currentHeader));
        resolver.outputFailure=null;
        physical.refresh();
        check(Files.readString(root.resolve("Entrada.md")).equals("[[./Depois.md#x|oi]]"));
        check(Files.readString(root.resolve("Depois.md")).equals(yaml));
        var full=dir.resolve("Physical.zip");
        NoteArchiveKt.prepareArchive(full,archiveStore,dir,"lab4",CollectionFormat.Legacy);
        var zipPlan=CollectionZipKt.inspectZip(full,Map.of(),(i,j)->kotlin.Unit.INSTANCE);
        var imported=new TreeStorage(ctx,Uri.parse("primary:sandbox"),null,true).authorize(3,"Imported");
        imported.refresh();
        CollectionZipKt.importSpace(imported,full,zipPlan,()->kotlin.Unit.INSTANCE);
        denied(()->CollectionZipKt.importSpace(imported,full,zipPlan,()->kotlin.Unit.INSTANCE));
        check(!physical.getSpaceId().equals(imported.getSpaceId()));
        for(var file:zipPlan.getHashes().entrySet())
            check(NoteStoreKt.revision(imported.bytes(imported.lookup(file.getKey()))).equals(file.getValue()));
        physical.newFolder("Pasta");
        physical.save(new Note(UUID.randomUUID(),"Futuro","Outra",0,null,null,"Pasta",null));
        Files.writeString(root.resolve("Pasta/outro.pdf"),"other");
        physical.refresh();
        denied(()->physical.relocate("Pasta","Renomeada",null));
        check(Files.readString(root.resolve("Pasta/outro.pdf")).equals("other"));
        var original=open("parent","A");
        Path a=parent.resolve("A"), marker=a.resolve(".vibrancy/space.json");
        check(original.getSpaceId()!=null && Files.exists(marker));
        check(Files.isDirectory(a.resolve("attachments")));
        denied(()->open("parent/A/.vibrancy",null));
        denied(()->open("parent/A","Segundo"));
        denied(()->new TreeStorage(ctx,Uri.parse("primary:parent"),"primary:parent-other").refresh());
        check(Files.notExists(a.resolve("Segundo")));
        check(original.entries().keySet().stream().noneMatch(p->p.startsWith(".vibrancy")));
        byte[] photo=Files.readAllBytes(Path.of(args[1]));
        ContentChecks.run(dir,photo,Files.readAllBytes(Path.of(args[1]).resolveSibling("p1.png")));
        String filename=original.addImage("png",photo);
        String folder="";
        UUID first=UUID.randomUUID();
        for(int depth=0;depth<=5;depth++) {
            if (depth>0) {
                folder=folder.isEmpty()?"d":folder+"/d";
                original.newFolder(folder);
            }
            if(depth==3 || depth==4) continue;
            String path=(folder.isEmpty()?"":folder+"/")+(depth==0?first.toString():"livre")+".md";
            String ref=PortableLinksKt.relativePath(path,"attachments/"+filename);
            original.addFile(path,("# Nota\n\n![foto]("+ref+")").getBytes(),null);
            check(original.addImage("png",photo).equals(filename));
            System.out.println("A01 "+path+" -> "+ref);
            var located=original.image(PortableLinksKt.imagePaths(path,ref));
            check(Arrays.equals(photo,original.bytes(located)));
            check(Arrays.equals(photo,Files.readAllBytes(a.resolve(path).getParent().resolve(ref))));
        }
        check(Files.exists(a.resolve("attachments/.nomedia")));
        var again=open("parent/A",null);
        check(again.getSpaceId().equals(original.getSpaceId()));
        check(again.getScope().equals(original.getScope()));
        check(again.inventory().size()==4);
        System.out.println("A01 JVM: 1 marker, 1 attachment, 4 notes, 4/4 references, depths 0,1,2,5");
        Path b=parent.resolve("B");
        copy(a,b);
        var clone=open("parent/B",null);
        check(again.getSpaceId().equals(clone.getSpaceId()));
        check(!again.getScope().equals(clone.getScope()));
        String before=Files.readString(a.resolve(first+".md"));
        var note=clone.read(first);
        clone.save(note.copy(first,"Edit",note.getBody(),note.getUpdatedAt(),note.getRevision(),
                note.getCreatedAt(),"",note.getHeadingBreak(),note.getConfirmedName()));
        check(before.equals(Files.readString(a.resolve(first+".md"))));
        check(!before.equals(Files.readString(b.resolve(first+".md"))));
        new DraftStore(dir.resolve("pending-"+again.getScope())).write(note);
        check(new DraftStore(dir.resolve("pending-"+clone.getScope())).read()==null);
        Files.writeString(parent.resolve("pai.md"),"texto");
        var outer=open("parent",null);
        check(outer.getNestedCount()==2 && outer.inventory().size()==1);
        denied(()->outer.image(new ImagePaths("A/attachments/"+filename,null)));
        denied(()->outer.newFolder("B/nova"));
        denied(()->outer.addFile("A/novo.md",new byte[]{1},null));
        var store=new NoteStore(dir);
        store.setTree$app(outer);
        Path zip=dir.resolve("outer.zip");
        NoteArchiveKt.prepareArchive(zip,store,dir,"test",CollectionFormat.Portable);
        try(var archive=new ZipFile(zip.toFile())) {
            check(archive.size()==1 && archive.stream().findFirst().get().getName().endsWith(".md"));
        }
        var cut=open("parent/A/d",null);
        check(cut.getSpaceId()==null && cut.inventory().size()==3);
        denied(()->cut.addImage("png",photo));
        check(Files.notExists(a.resolve("d/attachments")) && Files.notExists(a.resolve("d/.vibrancy")));
        check(PortableLinksKt.imagePaths("livre.md","../attachments/"+filename)==null);
        var old=Files.createDirectory(volume.resolve("legacy"));
        Files.writeString(old.resolve("livre.md"),"legado");
        var legacy=open("legacy",null);
        var scope=legacy.getScope();
        check(Files.notExists(old.resolve(".vibrancy")));
        resolver.interrupt=true;
        denied(()->open("sandbox","Interrupted"));
        resolver.interrupt=false;
        var adopted=open("legacy",null);
        check(adopted.getScope().equals(scope) && adopted.inventory().size()==1);
        check(Files.readString(old.resolve("livre.md")).equals("legado"));
        check(adopted.entries().size()==1);
        var unknown=Files.createDirectories(volume.resolve("unknown/.vibrancy"));
        Files.writeString(unknown.resolve("user"),"untouched");
        denied(()->open("unknown",null));
        check(Files.readString(unknown.resolve("user")).equals("untouched"));
        resolver.write=false;
        denied(again::refresh);
        check(again.inventory().isEmpty());
        resolver.write=true;
        resolver.hide=true;
        check(denied(again::refresh).contains("ocultou"));
        outer.refresh();
        check(outer.getNestedCount()==2 && outer.inventory().size()==1);
        resolver.hide=false;
        var newRoot=Files.createDirectories(b.resolve("attachments/.vibrancy"));
        denied(()->clone.image(new ImagePaths("attachments/"+filename,null)));
        denied(()->clone.addImage("png",photo));
        check(Files.isDirectory(newRoot));
        Files.writeString(marker,"{");
        denied(again::refresh);
        Files.writeString(marker,"{\"format\":2}");
        check(denied(again::refresh).contains("mais recente"));
        outer.refresh();
        check(outer.getNestedCount()==2 && outer.inventory().size()==1);
        Files.write(marker,SpaceRootKt.markerBytes(UUID.randomUUID()));
        denied(()->again.addFile("other.md",new byte[]{1},null));
        check(Files.notExists(a.resolve("other.md")));
        System.out.println("A02 JVM: parent, copies, child, legacy, interruption, hidden, unknown, malformed, future, permission");
        System.out.println("OK checks="+checks+" evidence="+dir);
    }
}
