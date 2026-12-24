import android.content.*;
import android.database.sqlite.*;
import android.net.Uri;
import com.vibrancy.android.*;
import java.nio.file.*;
import java.util.*;
import kotlin.Unit;
import kotlinx.coroutines.*;
import kotlinx.coroutines.sync.MutexKt;
import kotlin.coroutines.EmptyCoroutineContext;

public class Catalog extends Integration {
    // Private JVM process only. Forward to the original JDK implementation and count completions.
    static final java.util.concurrent.atomic.AtomicInteger hashes=new java.util.concurrent.atomic.AtomicInteger();
    public static class CountSha extends java.security.MessageDigestSpi {
        final java.security.MessageDigest digest;
        public CountSha() throws Exception { digest=java.security.MessageDigest.getInstance("SHA-256","SUN"); }
        protected void engineUpdate(byte b){digest.update(b);}
        protected void engineUpdate(byte[] b,int start,int len){digest.update(b,start,len);}
        protected void engineReset(){digest.reset();}
        protected byte[] engineDigest(){hashes.incrementAndGet();return digest.digest();}
    }
    static NoteStore store;
    static NoteIndex index;
    static TreeStorage tree;
    static ContentResolver r;
    static SQLiteDatabase db;
    static long start,first;
    static void reset(){
        db.queries=db.writes=r.queries=r.writes=r.md=r.reads=r.enumerated=0;
        r.bytes=first=0;
        hashes.set(0);
        start=System.nanoTime();
    }
    static void report(String stage,int expected){
        if(expected>=0)check(expected==hashes.get());
        System.out.printf(Locale.ROOT,"%s %.3f %.3f %d %d %d %d %d %d %d %d %d%n",stage,
            (System.nanoTime()-start)/1e6,first/1e6,r.enumerated,r.md,r.reads,r.bytes,hashes.get(),r.queries,r.writes,db.queries,db.writes);
    }
    static void reconcile(boolean audit) throws Exception {
        int failed=BuildersKt.<Integer>runBlocking(EmptyCoroutineContext.INSTANCE,(scope,cont)->
            NoteCatalogKt.reconcile(store,index,null,MutexKt.Mutex(false),Map.of(),audit,(rows,errors)->{
                if(first==0&&!rows.isEmpty()) first=System.nanoTime()-start;
                return Unit.INSTANCE;
            },cont));
        check(failed==0);
    }
    static void openIndex(){
        index=new NoteIndex(ctx,"-"+tree.getScope());
        tree.setCatalog(index);
        db=index.getWritableDatabase();
    }
    public static void main(String[] args) throws Exception {
        var counter=new java.security.Provider("Counter","1","Test counter") {};
        counter.put("MessageDigest.SHA-256",CountSha.class.getName());
        java.security.Security.insertProviderAt(counter,1);
        var dir=Path.of(args[0]);
        String name=args[1];
        int n=Integer.parseInt(args[2]);
        volume=dir.resolve("volume");
        var priv=dir.resolve(name+"-private");
        ctx=new Context(priv,volume);
        r=ctx.getContentResolver();
        tree=new TreeStorage(ctx,Uri.parse("primary:"+name),null).authorize(3,null);
        store=new NoteStore(priv);
        store.setTree$app(tree);
        openIndex();
        System.out.println(name+" "+n+" "+tree.getScope()+" "+tree.getSpaceId());
        check(index.catalog().isEmpty());
        System.out.println("phase ms first_ms enumerated md png bytes hashes SAFq SAFw SQLq SQLw");
        reset();
        tree.refresh();
        reconcile(false);
        report("cold",n);
        check(r.md==n&&r.reads==0&&index.catalog().size()==n);
        reset();
        tree.refresh();
        check(index.firstPage(null).size()==15);
        first=System.nanoTime()-start;
        reconcile(false);
        report("warm",0);
        check(r.md==0&&r.reads==0);
        var row=index.catalog().values().stream().filter(x->!x.getPath().contains("/")).findFirst().get();
        UUID id=row.getHeader().getId();
        reset();
        var note=store.read(id);
        report("read",1);
        reset();
        check(index.incoming(row.getPath()).size()==2);
        check(index.expecting(id.toString()).size()==2);
        check(index.incoming("attachments/p0.png").size()==15);
        check(index.outgoing(id,note.getRevision()).size()==5);
        report("queries",0);
        check(index.pending().isEmpty());
        reset();
        reconcile(true);
        report("audit",n+n/5);
        check(r.md==n&&r.reads==n/5);
        check(index.outgoing(id,note.getRevision()).stream().allMatch(x->x.getState().equals("Observed")));
        index.close();
        if(!name.equals("B"))return;
        Files.copy(Files.list(priv.resolve("cache")).findFirst().get(),dir.resolve("copy.db"));
        openIndex();
        var move=index.catalog().values().stream().filter(x->!x.getPath().contains("/")&&!x.getHeader().getId().equals(id)).findFirst().get();
        var destination="d0/"+move.getPath();
        reset();
        tree.relocate(move.getPath(),destination,move.getHeader());
        reconcile(false);
        report("move",-1);
        check(index.incoming(destination).size()==2&&index.incoming(move.getPath()).isEmpty());
        check(index.catalog().get(move.getHeader().getId()).getPath().equals(destination));
        note=tree.read(id);
        reset();
        var edited=new Note(id,"Alterada",note.getBody()+"\n![pendente](missing.png)",note.getUpdatedAt(),
            note.getRevision(),note.getCreatedAt(),note.getDirectory(),note.getHeadingBreak());
        var saved=tree.save(edited);
        report("save",5);
        check(r.reads==0);
        index.close();
        openIndex();
        check(!index.catalog().containsKey(id));
        reset();
        tree.refresh();
        reconcile(false);
        report("recover",1);
        check(r.md==1&&r.reads==0);
        check(index.outgoing(id,note.getRevision()).isEmpty()&&index.pending().size()==1);
        check(index.incoming("missing.png").size()==1);
        var path=volume.resolve(name).resolve(row.getPath());
        var stamp=Files.getLastModifiedTime(path);
        Files.writeString(path,Files.readString(path).replace("missing","changed"));
        Files.setLastModifiedTime(path,stamp);
        tree.refresh();
        reconcile(true);
        check(index.outgoing(id,saved.getRevision()).isEmpty());
        check(index.incoming("changed.png").size()==1);
        denied(()->tree.save(saved));
        tree.refresh();
        reconcile(false);
        check(index.incoming("changed.png").size()==1);
        var latest=index.catalog().get(id);
        var old=latest.getHeader();
        var fake=new NoteHeader(id,"wrong",0,null,"wrong");
        db.failEdge=true;
        check(!index.put(List.of(new PreparedRow(new IndexRow(fake,latest.getStamp(),latest.getPath(),latest.getOrigin()),
            IndexedPreview.Companion.from(""),"[x](test.md)"))));
        db.failEdge=false;
        check(index.catalog().get(id).getHeader().equals(old)&&index.incoming("changed.png").size()==1);
        var root=volume.resolve(name);
        var src=root.resolve("attachments/p0.png");
        Files.copy(src,root.resolve("Café.png"));
        Files.copy(src,root.resolve("CAFE\u0301.png"));
        var digest=NoteStoreKt.revision(Files.readAllBytes(src));
        tree.refresh();
        reconcile(true);
        check(index.candidates(digest).size()==3);
        check(index.collisions("café.png").size()==2);
        var bad=root.resolve(index.candidates(digest).get(0));
        Files.write(bad,Files.readAllBytes(src.resolveSibling("p1.png")));
        check(!tree.candidate(digest,"png",null).getFirst().getPath().equals(bad.getFileName().toString()));
        check(index.candidates(digest).size()==2);
        var managed=tree.addImage("png",Files.readAllBytes(src));
        var link="attachments/"+managed;
        var managedNote=tree.read(id);
        var posted=tree.save(new Note(id,"Managed","![x]("+link+")",0,managedNote.getRevision(),null,"","\n\n"));
        reconcile(false);
        check(index.expecting(digest).size()==1);
        check(index.outgoing(id,posted.getRevision()).get(0).getEvidence().equals("Address"));
        var same=root.resolve(link);
        var at=Files.getLastModifiedTime(same);
        Files.write(same,Files.readAllBytes(src.resolveSibling("p1.png")));
        Files.setLastModifiedTime(same,at);
        denied(()->tree.resolveImage(new ImagePaths(link,null)));
        check(index.expecting(digest).get(0).getState().equals("Unverified"));
        var draft=priv.resolve("pending-note-"+tree.getScope());
        new DraftStore(draft).write(posted);
        var unchanged=Files.readAllBytes(path);
        for(var failure:List.of(new java.nio.file.AccessDeniedException("test"),new java.io.IOException("ENOSPC"))){
            r.outputFailure=failure;
            denied(()->tree.save(posted));
            r.outputFailure=null;
            check(Arrays.equals(unchanged,Files.readAllBytes(path)));
            tree.refresh();
            reconcile(false);
            check(index.expecting(digest).size()==1);
        }
        check(new DraftStore(draft).read().getId().equals(posted.getId()));
        r.write=false;
        denied(()->tree.refresh());
        r.write=true;
        tree.refresh();
        check(index.catalog().size()==n);
        index.close();
        System.out.println("PASS "+checks);
    }
}
