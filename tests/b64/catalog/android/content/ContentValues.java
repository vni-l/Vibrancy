package android.content;
public class ContentValues {
    public final java.util.Map<String,Object> data=new java.util.LinkedHashMap<>();
    public void put(String k,String v){data.put(k,v);}
    public void put(String k,Long v){data.put(k,v);}
    public void put(String k,byte[] v){data.put(k,v);}
}
