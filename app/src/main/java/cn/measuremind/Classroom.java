package cn.measuremind;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

final class Classroom extends SQLiteOpenHelper {
    Classroom(Context context) { super(context,"classroom.db",null,2); }
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tasks(id INTEGER PRIMARY KEY,title TEXT,mode TEXT,hint TEXT)");
        db.execSQL("CREATE TABLE results(id INTEGER PRIMARY KEY,task INTEGER,student TEXT,mode TEXT,estimate REAL,value REAL,created INTEGER,source TEXT)");
        demo(db);
    }
    private void demo(SQLiteDatabase db) {
        db.execSQL("INSERT OR REPLACE INTO tasks VALUES (1,'课桌有多长？','length','一张 A4 纸的长边约 30 厘米。桌边能排几张？估完再量两端。'),"+
            "(2,'课本封面有多大？','area','估一估封面的长和宽，相乘后填入面积。再依次标出四角。'),"+
            "(3,'书角是直角吗？','angle','先看书角像不像 90°。沿一条边取点，再点书角和另一条边。')");
    }
    public void onUpgrade(SQLiteDatabase db,int from,int to) { if(from<2) demo(db); }
    Cursor query(String sql,String... args) { return getReadableDatabase().rawQuery(sql,args); }
    void exec(String sql,Object... args) { getWritableDatabase().execSQL(sql,args); }
    static double error(double guess,double measured) {
        if (!(measured > 0) || !Double.isFinite(measured) || !Double.isFinite(guess)) return 0;
        return 100 * Math.abs(guess - measured) / measured;
    }
}
