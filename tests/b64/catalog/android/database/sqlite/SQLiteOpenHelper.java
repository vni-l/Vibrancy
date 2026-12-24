package android.database.sqlite;
import android.content.Context;
public abstract class SQLiteOpenHelper {
    SQLiteDatabase db;
    int version;
    boolean ready;
    public SQLiteOpenHelper(Context c,String path,SQLiteDatabase.CursorFactory f,int version){
        db=new SQLiteDatabase(path);
        this.version=version;
    }
    public abstract void onCreate(SQLiteDatabase db);
    public abstract void onUpgrade(SQLiteDatabase db,int old,int next);
    public SQLiteDatabase getReadableDatabase(){return getWritableDatabase();}
    public SQLiteDatabase getWritableDatabase(){
        if(!ready){
            var cur=db.rawQuery("pragma user_version",null);
            cur.moveToFirst();
            int old=cur.getInt(0);
            if(old!=version){
                db.beginTransaction();
                if(old==0)onCreate(db);else onUpgrade(db,old,version);
                db.execSQL("pragma user_version="+version);
                db.setTransactionSuccessful();
                db.endTransaction();
            }
            ready=true;
        }
        return db;
    }
    public void close(){db.close();}
}
