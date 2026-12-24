import com.vibrancy.android.*;
import java.util.*;
import java.nio.file.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;

class ContentChecks extends Integration {
    static void run(Path dir,byte[] a,byte[] b) throws Exception {
        var base=Files.createDirectory(volume.resolve("content"));
        var tree=open("content","D");
        var other=open("content/D",null);
        var root=base.resolve("D");
        var r=ctx.getContentResolver();
        long start=System.nanoTime();
        String hash="";
        for(int i=0;i<20;i++) hash=NoteStoreKt.revision(a);
        System.out.println("A04 SHA256 ns/PNG="+(System.nanoTime()-start)/20+" bytes="+a.length);
        var pool=Executors.newFixedThreadPool(4);
        var jobs=new ArrayList<Future<String>>();
        int writes=r.writes;
        try {
            for(int i=0;i<8;i++) {
                var storage=i%2==0?tree:other;
                jobs.add(pool.submit(()->storage.addImage("png",a)));
            }
            for(var job:jobs) {
                String name=job.get();
                check(name.equals(hash+".png"));
                System.out.println("A04 insertion "+name);
            }
        } finally { pool.shutdownNow(); }
        System.out.println("A04 output streams incl. markers="+(r.writes-writes));
        var path="attachments/"+hash+".png";
        var file=root.resolve(path);
        check(Arrays.equals(Files.readAllBytes(file),a));
        check(ImageIO.read(file.toFile())!=null);
        try(var list=Files.list(file.getParent())) {check(list.filter(p->p.toString().endsWith(".png")).count()==1);}
        denied(()->tree.addImage("jpg",a));
        denied(()->tree.addImage("png",Arrays.copyOf(a,a.length-1)));
        var time=Files.getLastModifiedTime(file);
        check(a.length==b.length);
        Files.write(file,b);
        Files.setLastModifiedTime(file,time);
        var paths=new ImagePaths(path,null);
        denied(()->tree.image(paths));
        denied(()->tree.addImage("png",a));
        check(Arrays.equals(Files.readAllBytes(file),b));
        Files.write(file,a);
        String version=tree.addImage("png",b);
        check(!version.equals(file.getFileName().toString()));
        int reads=r.reads;
        check(Arrays.equals(tree.resolveImage(paths).getSecond(),a));
        check(r.reads-reads==1);
        System.out.println("A04 direct PNG descriptor opens="+(r.reads-reads));
        tree.newFolder("sub");
        tree.newFolder("dest");
        String literal="`![](nao.png)`\r\n";
        String body="# A\r\n"+literal+"![á](../"+path+"#f \"título\")\r\n";
        tree.addFile("sub/n.md",body.getBytes(),null);
        tree.addFile("fora.md",("[n](sub/n.md)\r\n![]("+path+")").getBytes(),null);
        tree.refresh();
        tree.relocate("sub","dest/sub",null);
        check(Files.readString(root.resolve("dest/sub/n.md")).equals(body.replace("../","../../")));
        check(Files.readString(root.resolve("fora.md")).startsWith("[n](dest/sub/n.md)"));
        System.out.println("A06 dest/sub/n.md incoming and photo OK");
        Files.writeString(root.resolve("fora.md"),"\r\nexterna",StandardOpenOption.APPEND);
        tree.refresh();
        tree.relocate("dest/sub","dest/nova",null);
        var id=tree.getIds().get("dest/nova/n.md");
        tree.relocate("dest/nova/n.md","n.md",NoteHeaderKt.header(tree.read(id)));
        check(Files.readString(root.resolve("n.md")).equals(body.replace("../","")));
        check(Files.readString(root.resolve("fora.md")).equals("[n](n.md)\r\n![]("+path+")\r\nexterna"));
        System.out.println("A06 n.md incoming, CRLF, title, fragment, external edit OK");
        tree.delete(tree.read(id));
        check(Arrays.equals(Files.readAllBytes(file),a));
        Files.move(file,root.resolve("cópia.png"));
        Files.write(root.resolve("homonimo.png"),b);
        tree.refresh();
        String body10="![](cópia.png)\n".repeat(7)+("![](../../"+path+")\n").repeat(3);
        Files.writeString(root.resolve("recorte.md"),body10);
        int index=0;
        var uses=PortableLinksKt.imageUses(body10,"recorte.md",null).iterator();
        while(uses.hasNext()) {
            var use=uses.next();
            var result=use.getPaths()==null?tree.provenCandidate(use):tree.image(use.getPaths());
            check(result.getPath().equals("cópia.png"));
            check((index<7)==(use.getPaths()!=null));
            System.out.println("A03 "+(index++)+" "+use.getRange()+" "+use.getGroup().getValue()+" -> "+result.getPath());
        }
        check(index==10);
        check(tree.resolveImage(paths).getFirst().getPath().equals("cópia.png"));
        check(Files.readString(root.resolve("recorte.md")).equals(body10));
        check(tree.image(new ImagePaths("sub/homonimo.png",null))==null);
        check(tree.image(new ImagePaths("attachments/"+UUID.randomUUID()+".png",null))==null);
        System.out.println("A03 no evidence: 0/2 associated");
    }
}
