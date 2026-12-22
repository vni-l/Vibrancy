package android.database.sqlite;
import android.content.ContentValues;
import android.database.Cursor;
import java.util.*;
import java.io.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public class SQLiteDatabase {
    public interface CursorFactory {}
    Process process;
    PrintWriter input;
    BufferedReader output;
    boolean success;
    public int queries,writes;
    public boolean failEdge;
    SQLiteDatabase(String path){
        try {
            process=new ProcessBuilder("python3","tests/b64/catalog/sqlite_bridge.py",path)
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
            input=new PrintWriter(process.getOutputStream());
            output=process.inputReader();
        } catch(IOException ex){throw new AssertionError(ex);}
    }
    public void close(){input.close();try{if(process.waitFor()!=0)throw new AssertionError();}catch(Exception e){throw new AssertionError(e);}}
    public void beginTransaction(){success=false;execSQL("BEGIN");}
    public void setTransactionSuccessful(){success=true;}
    public void endTransaction(){execSQL(success?"COMMIT":"ROLLBACK");}
    public void execSQL(String sql){execSQL(sql,null);}
    public void execSQL(String sql,Object[] args){
        if(failEdge&&sql.contains("INSERT INTO edges"))throw new SQLiteException();
        if(!Set.of("BEGIN","COMMIT","ROLLBACK").contains(sql))writes++;
        run(sql,args);
    }
    public long replaceOrThrow(String table,String hack,ContentValues v){
        execSQL("REPLACE INTO "+table+"("+String.join(",",v.data.keySet())+") VALUES("+
            String.join(",",Collections.nCopies(v.data.size(),"?"))+")",v.data.values().toArray());
        return 1;
    }
    public int delete(String table,String where,String[] args){execSQL("DELETE FROM "+table+" WHERE "+where,args);return 1;}
    String encode(Object v){
        if(v==null)return "-";
        if(v instanceof Number)return "i"+v;
        return (v instanceof byte[]?"b":"s")+Base64.getEncoder().encodeToString(v instanceof byte[] b?b:v.toString().getBytes(UTF_8));
    }
    public Cursor rawQuery(String sql,String[] args){queries++;return run(sql,args);}
    Cursor run(String sql,Object[] args){
        input.print(encode(sql));
        if(args!=null)for(Object a:args)input.print("\t"+encode(a));
        input.println();input.flush();
        List<String[]> rows=new ArrayList<>();
        try{
            for(String line;!".".equals(line=output.readLine());)rows.add(line.split("\t",-1));
        }catch(IOException e){throw new AssertionError(e);}
        return new Cursor(){
            int i=-1;
            public boolean moveToFirst(){i=-1;return moveToNext();}
            public boolean moveToNext(){return ++i<rows.size();}
            public boolean isNull(int k){return rows.get(i)[k].equals("-");}
            public String getString(int k){return isNull(k)?null:new String(Base64.getDecoder().decode(rows.get(i)[k]),UTF_8);}
            public long getLong(int k){return Long.parseLong(getString(k));}
            public int getInt(int k){return Integer.parseInt(getString(k));}
            public android.os.Bundle getExtras(){return null;}
            public void close(){}
        };
    }
}
