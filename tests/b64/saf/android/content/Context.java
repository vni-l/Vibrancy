package android.content;

import java.io.File;
import java.nio.file.Path;
import java.util.*;

public class Context {
    final File dir;
    final ContentResolver resolver;
    final Map<String,SharedPreferences> prefs = new HashMap<>();
    public Context(Path dir, Path root) { this.dir=dir.toFile(); resolver=new ContentResolver(root); }
    public File getCacheDir() { return new File(dir,"cache"); }
    public File getFilesDir() { return dir; }
    public ContentResolver getContentResolver() { return resolver; }
    public SharedPreferences getSharedPreferences(String key, int mode) {
        return prefs.computeIfAbsent(key,k->new SharedPreferences.Memory());
    }
}
