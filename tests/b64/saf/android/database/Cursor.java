package android.database;

import android.os.Bundle;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public interface Cursor extends Closeable {
    default boolean isNull(int k){ return getString(k)==null; }
    boolean moveToFirst();
    boolean moveToNext();
    String getString(int i);
    long getLong(int i);
    int getInt(int i);
    Bundle getExtras();

    class Rows implements Cursor {
        final List<Path> rows;
        final Path volume;
        int index=-1;
        public Rows(Path volume, List<Path> rows) { this.volume=volume; this.rows=rows; }
        public boolean moveToFirst() { index=-1; return moveToNext(); }
        public boolean moveToNext() { return ++index < rows.size(); }
        public String getString(int i) {
            Path p=rows.get(index);
            return switch(i) {
                case 0 -> "primary:"+volume.relativize(p);
                case 1 -> p.getFileName().toString();
                case 2 -> Files.isDirectory(p) ? "vnd.android.document/directory" : "application/octet-stream";
                default -> throw new AssertionError(i);
            };
        }
        public long getLong(int i) {
            File f=rows.get(index).toFile();
            return i==4 ? f.length() : f.lastModified();
        }
        public int getInt(int i) { return 0xffff; }
        public Bundle getExtras() { return new Bundle(); }
        public void close() {}
    }
}
