package cn.measuremind;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

final class Classroom extends SQLiteOpenHelper {
    Classroom(Context context) { super(context,"classroom.db",null,1); }
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tasks(id INTEGER PRIMARY KEY,title TEXT,mode TEXT,hint TEXT)");
        db.execSQL("CREATE TABLE results(id INTEGER PRIMARY KEY,task INTEGER,student TEXT,mode TEXT,estimate REAL,value REAL,created INTEGER,source TEXT)");
        db.execSQL("INSERT INTO tasks VALUES (1,'课桌有多长？','length','先用手掌估算，再选桌面长边的两个端点。'),"+
            "(2,'课本封面有多大？','area','先估长和宽，再沿封面四角依次取点，别交叉连线。'),"+
            "(3,'书角是直角吗？','angle','观察一本书的封面。依次选边上的一点、顶点和另一条边上的一点。')");
    }
    public void onUpgrade(SQLiteDatabase db,int from,int to) { throw new IllegalStateException("Unknown schema"); }
    Cursor query(String sql,String... args) { return getReadableDatabase().rawQuery(sql,args); }
    void exec(String sql,Object... args) { getWritableDatabase().execSQL(sql,args); }
    static double error(double guess,double measured) {
        if (!(measured > 0) || !Double.isFinite(measured) || !Double.isFinite(guess)) return 0;
        return 100 * Math.abs(guess - measured) / measured;
    }
}
