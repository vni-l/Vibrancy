package android.net;

public record Uri(String id, boolean listing) {
    public String getAuthority() { return "com.android.externalstorage.documents"; }
    public String toString() { return id; }
    public static Uri parse(String id) { return new Uri(id, false); }
}
