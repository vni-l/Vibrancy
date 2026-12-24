package android.content;

import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class ContentResolver {
    public int reads,writes,md,queries,enumerated;
    public long bytes;
    public IOException outputFailure;
    public boolean write=true, hide=false, interrupt=false;
    public final List<Uri> grants = new ArrayList<>();
    public final Path volume;
    ContentResolver(Path root) { volume=root; }
    public Path path(Uri uri) {
        Path p=volume.resolve(uri.id().substring("primary:".length())).normalize();
        if (!p.startsWith(volume)) throw new AssertionError("escape");
        return p;
    }
    public List<UriPermission> getPersistedUriPermissions() {
        return grants.stream().map(u->new UriPermission(u,write)).toList();
    }
    public void takePersistableUriPermission(Uri u,int flags) { grants.add(u); }
    public Cursor query(Uri u,String[] columns,String selection,String[] params,String sort) throws IOException {
        queries++;
        Path p=path(u);
        if (Files.notExists(p)) return null;
        if (!u.listing()) return new Cursor.Rows(volume,List.of(p));
        try (var files=Files.list(p)) {
            var list=files.filter(f->!hide || !f.getFileName().toString().equals(".vibrancy")).toList();
            enumerated+=list.size();
            return new Cursor.Rows(volume,list);
        }
    }
    public AssetFileDescriptor openAssetFileDescriptor(Uri u,String mode) {
        if (u.id().endsWith(".png")) reads++;
        if (u.id().endsWith(".md")) md++;
        bytes+=path(u).toFile().length();
        return new AssetFileDescriptor(path(u).toFile());
    }
    public InputStream openInputStream(Uri u) throws IOException { bytes+=path(u).toFile().length(); return Files.newInputStream(path(u)); }
    public OutputStream openOutputStream(Uri u,String mode) throws IOException {
        if (outputFailure!=null) throw outputFailure;
        if (interrupt && u.id().endsWith("/space.json")) throw new IOException("interrupção");
        writes++;
        return Files.newOutputStream(path(u));
    }
}
