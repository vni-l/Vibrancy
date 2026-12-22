package android.content.res;

import java.io.*;

public record AssetFileDescriptor(File file) implements Closeable {
    public long getLength() { return file.length(); }
    public FileInputStream createInputStream() throws IOException { return new FileInputStream(file); }
    public void close() {}
}
