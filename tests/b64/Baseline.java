package com.vibrancy.test.b64;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.Debug;
import android.provider.DocumentsContract;
import com.vibrancy.android.*;
import java.nio.file.*;
import java.util.*;
import kotlin.Unit;
import kotlin.coroutines.EmptyCoroutineContext;
import kotlinx.coroutines.BuildersKt;
import kotlinx.coroutines.sync.MutexKt;

/** Runs inside the unchanged Lab. No Activity, navigation, settings or parent inventory. */
public final class Baseline extends Instrumentation {
    private static final String ROOT = "primary:VibLab62";
    private static final String FILE = "4873c298-3706-4fd2-a8ba-b9cd22664534.md";
    private static final UUID ID = UUID.fromString(FILE.substring(0,36));
    private String base, mode, size, round;
    private long start;
    private int sample;
    private final StringBuilder result = new StringBuilder();

    @Override public void onCreate(Bundle args) {
        base = args.getString("base");
        mode = args.getString("mode");
        size = args.getString("size");
        round = args.getString("round");
        start();
    }
    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
    private TreeStorage tree(String suffix) throws ReflectiveOperationException {
        android.net.Uri grant = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", ROOT);
        String id = ROOT+"/"+base+"/"+suffix;
        return new TreeStorage(getTargetContext(),grant,id,true);
    }
    private void log(String metric,long value) {
        result.append(size+","+round+","+sample+","+metric+","+value+"\n");
    }
    private void mark(String metric) { log(metric,System.nanoTime()-start); }

    @Override public void onStart() {
        Bundle out = new Bundle();
        try {
            check(base.matches("B64_[0-9]{10}") && size.matches("25|200|1000|large") && round.matches("[0-5]"));
            check(getTargetContext().getPackageName().equals("com.local.notedesk.android.lab"));
            execute();
            out.putString("stream","\n"+result+"OK\n");
            finish(-1,out);
        } catch(Throwable e) {
            out.putString("stream","\n"+result+android.util.Log.getStackTraceString(e));
            finish(1,out);
        }
    }

    private void execute() throws Exception {
        String name = size+"_"+round;
        String version = getTargetContext().getPackageManager()
            .getPackageInfo(getTargetContext().getPackageName(),0).versionName;
        TreeStorage t = tree(name);
        Path dir = getTargetContext().getCacheDir().toPath().resolve(base);
        Files.createDirectories(dir);
        NoteStore store = new NoteStore(dir);
        store.setTree$app(t);
        int n = size.equals("large") ? 25 : Integer.parseInt(size);
        boolean cold = mode.equals("cold");
        start = System.nanoTime();
        t.refresh();
        mark(mode+".refresh");
        check(t.inventory().size()==n && t.getIds().get(FILE).equals(ID));
        if (mode.equals("physical")) {
            TreeStorage test=tree("physical");
            test.refresh();
            check(test.entries().isEmpty());
            check(test.getSpaceId()==null);
            byte[] image=t.bytes(t.lookup("attachments/p0.png"));
            String photo="attachments/"+test.addImage("png",image);
            String text="---\r\nx: 1\r\n---\r\n# Outro\r\nOlá?\r\n![Imagem]("+photo+")";
            Note note=test.save(new Note(UUID.randomUUID()," Ideias ",text,0,null,null,"",null));
            check(Arrays.equals(test.bytes(test.lookup("Ideias.md")),text.getBytes("UTF-8")));
            test.save(new Note(UUID.randomUUID(),"Entrada","[Ir](Ideias.md#x)",0,null,null,"",null));
            Note renamed=test.save(note.copy(note.getId(),"Avó",text,note.getUpdatedAt(),note.getRevision(),
                note.getCreatedAt(),"",null,note.getConfirmedName()));
            check(renamed.getUpdatedAt()==note.getUpdatedAt());
            check(new String(test.bytes(test.lookup("Entrada.md")),"UTF-8").equals("[Ir](Av%C3%B3.md#x)"));
            store.setTree$app(test);
            check(!NoteArchiveKt.exportPage(dir.resolve("page.zip"),store,dir,renamed).getPartial());
            check(test.addImage("png",image).equals(photo.substring("attachments/".length())));
            Path full=dir.resolve("space.zip");
            check(!NoteArchiveKt.prepareArchive(full,store,dir,version,CollectionFormat.Legacy).getPartial());
            ZipPlan plan=CollectionZipKt.inspectZip(full,Collections.emptyMap(),(i,j)->Unit.INSTANCE);
            check(plan.getNotes()==2 && plan.getImages()==1 && plan.getUnresolvedImages()==0);
            TreeStorage dst=tree("imported");
            CollectionZipKt.importSpace(dst,full,plan,()->Unit.INSTANCE);
            check(dst.inventory().size()==2 && Arrays.equals(image,dst.bytes(dst.lookup(photo))));
            check(Arrays.equals(dst.bytes(dst.lookup("Avó.md")),text.getBytes("UTF-8")));
            check(Arrays.equals(test.bytes(test.lookup("Entrada.md")),dst.bytes(dst.lookup("Entrada.md"))));
            check(new AttachmentPreviews(dir.toFile()).decode(false,()->dst.stream(dst.lookup(photo)))!=null);
            result.append("Root without marker, Markdown, rename, links, PNG dedup, ZIP page/full, import and decode OK\n");
        } else if (cold || mode.equals("rebuild")) {
            String key = cold ? "E01" : "E02";
            try(NoteIndex index = new NoteIndex(getTargetContext(),"-lab4-"+base+"-"+name)) {
                check(index.firstPage(null).isEmpty()!=cold);
                if(cold) mark(key+".page");
                int errors = BuildersKt.<Integer>runBlocking(EmptyCoroutineContext.INSTANCE,
                    (scope,c)->NoteCatalogKt.reconcile(store,index,null,MutexKt.Mutex(false),Collections.emptyMap(),false,
                    (list,fail)->{ if(sample++==0 && !list.isEmpty()) mark(key+".firstBatch"); return Unit.INSTANCE; },c));
                sample=0;
                mark(key+".complete");
                check(errors==0 && index.catalog().size()==n);
            }
        } else if(mode.equals("short")) {
            AttachmentPreviews photos = new AttachmentPreviews(dir.toFile());
            TreeStorage inputs = tree("input");
            inputs.refresh();
            for (sample=0;sample<=20;sample++) {
                start=System.nanoTime();
                Note note=store.read(ID);
                mark("E03.text");
                for(int i=0;i<=3;i++) {
                    TreeEntry f=t.image(new ImagePaths("attachments/p"+(i%3)+".png",null));
                    check(photos.decode(i==3,()->t.stream(f))!=null);
                    if(i!=1) mark(i==0?"E03.first":i==2?"E03.all":"E03.zoom");
                }
                start=System.nanoTime();
                t.save(note.copy(ID,note.getTitle(),note.getBody()+"\nLinha",note.getUpdatedAt(),
                       note.getRevision(),note.getCreatedAt(),"",note.getHeadingBreak(),note.getConfirmedName()));
                mark("E04.save");
                t.save(note.copy(ID,note.getTitle(),note.getBody(),note.getUpdatedAt(),t.read(ID).getRevision(),note.getCreatedAt(),"",note.getHeadingBreak(),note.getConfirmedName()));
                byte[] data=inputs.bytes(inputs.lookup(sample+".png"));
                start=System.nanoTime();
                String a=t.addImage("png",data);
                mark("E06.new");
                start=System.nanoTime();
                check(a.equals(t.addImage("png",data)));
                mark("E06.repeat");
                log("E06.size",t.lookup("attachments/"+a).getStamp().getSize());
                log("E08.pssKb",Debug.getPss());
            }
        } else if(mode.equals("move")) {
            for(sample=0;sample<=20;sample++) {
                NoteHeader header=NoteHeaderKt.header(t.read(ID));
                start=System.nanoTime();
                t.relocate(FILE,"d0/"+FILE,header);
                mark("E05.move");
                t.relocate("d0/"+FILE,FILE,NoteHeaderKt.header(t.read(ID)));
            }
        } else if(mode.equals("export")) {
            for(CollectionFormat f:CollectionFormat.values()) {
                String key="E07."+f.name();
                Path zip=dir.resolve(name+f.name()+".zip");
                start=System.nanoTime();
                check(!NoteArchiveKt.prepareArchive(zip,store,dir,version,f).getPartial());
                mark(key+".prepare");
                start=System.nanoTime();
                ZipPlan plan=CollectionZipKt.inspectZip(zip,Collections.emptyMap(),(i,j)->Unit.INSTANCE);
                mark(key+".inspect");
                check(plan.getNotes()==n && plan.getUnresolvedImages()==0);
            }
        } else if(mode.startsWith("restore")) {
            CollectionFormat f=CollectionFormat.valueOf(mode.substring(7));
            TreeStorage dst=tree("out"+name+f.name());
            dst.refresh();
            check(dst.entries().isEmpty());
            Path zip=dir.resolve(name+f.name()+".zip");
            ZipPlan plan=CollectionZipKt.inspectZip(zip,Collections.emptyMap(),(i,j)->Unit.INSTANCE);
            start=System.nanoTime();
            Map<String,String> before=dst.validateRestore(plan);
            CollectionZipKt.restoreZip(zip,plan,p->{dst.newFolder(p); return Unit.INSTANCE;},
                (p,b)->{dst.addFile(p,b,plan.getSpace()==null?null:plan.getSpace().get(p));return Unit.INSTANCE;},
                (i,j)->Unit.INSTANCE);
            mark("E07."+f.name()+".write");
            dst.refresh();
            dst.checkRestoredSpace(plan);
            dst.verifyUnion(plan,before);
            for(Map.Entry<String,String> e:plan.getHashes().entrySet())
                check(NoteStoreKt.revision(dst.bytes(dst.lookup(e.getKey()))).equals(e.getValue()));
            mark("E07."+f.name()+".verified");
        } else throw new IllegalArgumentException();
        log("E08.pssKb."+mode,Debug.getPss());
    }
}
