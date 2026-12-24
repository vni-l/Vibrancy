package android.provider;

import android.content.ContentResolver;
import android.net.Uri;
import java.io.*;
import java.nio.file.*;

public class DocumentsContract {
    public static String getTreeDocumentId(Uri u) { return u.id(); }
    public static String getDocumentId(Uri u) { return u.id(); }
    public static Uri buildDocumentUriUsingTree(Uri tree,String id) { return Uri.parse(id); }
    public static Uri buildChildDocumentsUriUsingTree(Uri tree,String id) { return new Uri(id,true); }
    public static Uri createDocument(ContentResolver r,Uri parent,String mime,String name) throws IOException {
        Path p=r.path(parent).resolve(name);
        if (mime.equals("vnd.android.document/directory")) Files.createDirectory(p);
        else Files.createFile(p);
        return Uri.parse(parent.id()+"/"+name);
    }
    public static Uri moveDocument(ContentResolver r,Uri u,Uri from,Uri to) throws IOException {
        Path p=r.path(u);
        if(!p.getParent().equals(r.path(from))) throw new IOException();
        Files.move(p,r.path(to).resolve(p.getFileName()));
        return Uri.parse(to.id()+"/"+p.getFileName());
    }
    public static Uri renameDocument(ContentResolver r,Uri u,String name) throws IOException {
        Path p=r.path(u);
        Files.move(p,p.resolveSibling(name));
        return Uri.parse(u.id().substring(0,u.id().lastIndexOf('/')+1)+name);
    }
    public static boolean deleteDocument(ContentResolver r,Uri u) throws IOException {
        Files.delete(r.path(u));
        return true;
    }
}
