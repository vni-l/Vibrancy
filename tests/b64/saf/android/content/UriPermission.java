package android.content;

import android.net.Uri;

public record UriPermission(Uri uri, boolean write) {
    public Uri getUri() { return uri; }
    public boolean isReadPermission() { return true; }
    public boolean isWritePermission() { return write; }
}
