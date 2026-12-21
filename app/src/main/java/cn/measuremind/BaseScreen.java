package cn.measuremind;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.Locale;

public abstract class BaseScreen extends Activity {
    static final int INK=0xfff6f6f7, MUTED=0xffb3b5bd, TEAL=0xffffd454;
    static final String[] MODES={"length","area","angle"}, NAMES={"长度","面积","角度"};
    LinearLayout body;
    Classroom db;
    protected void onCreate(Bundle b){super.onCreate(b); db=new Classroom(this);}
    protected void onDestroy(){if(db!=null)db.close();super.onDestroy();}
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    static String label(String m){return "area".equals(m)?"面积":"angle".equals(m)?"角度":"长度";}
    static String unit(String m){return "area".equals(m)?"cm²":"angle".equals(m)?"°":"cm";}
    static double scale(String m){return "area".equals(m)?10000:"angle".equals(m)?1:100;}
    static String fmt(double x,String m){return String.format(Locale.CHINA,"%.2f %s",x*scale(m),unit(m));}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    void go(Class<?> screen){startActivity(new Intent(this,screen));}
    void page(String title,String sub){
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(0xff101114);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        scroll.setOnApplyWindowInsetsListener((v,i)->{
            if(Build.VERSION.SDK_INT>=30){
                Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(in.left,in.top,in.right,in.bottom);
            }else{
                v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            }
            return i;
        });
        body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20),dp(18),dp(20),dp(36));
        scroll.addView(body);
        setContentView(scroll);
        scroll.requestApplyInsets();
        TextView back=text(body,this instanceof MainActivity?"量知    /    MEASUREMIND":"‹   返回",15,TEAL,true);
        back.setMinHeight(dp(44));
        if(!(this instanceof MainActivity)) back.setOnClickListener(v->finish());
        text(body,title,28,INK,true);
        text(body,sub,14,MUTED,false);
        gap(body,8);
    }
    void gap(ViewGroup p,int n){p.addView(new Space(this),-1,dp(n));}
    LinearLayout card(){return card(body,0xff1e2025);}
    LinearLayout card(int color){return card(body,color);}
    LinearLayout card(ViewGroup parent,int color){
        gap(parent,12);
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18),dp(15),dp(18),dp(16));
        GradientDrawable g=new GradientDrawable();
        g.setColor(color);g.setCornerRadius(dp(22));g.setStroke(dp(1),0x10114f40);
        box.setBackground(g); parent.addView(box,-1,-2);
        return box;
    }
    TextView text(ViewGroup p,String s,int size,int color,boolean bold){
        TextView t=new TextView(this);
        t.setText(s);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(dp(2),1f);
        t.setPadding(0,dp(4),0,dp(4));
        p.addView(t,-1,-2);
        return t;
    }
    Button button(ViewGroup p,String s,int icon,View.OnClickListener click){
        gap(p,10);
        Button b=new Button(this);
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33ffffff),getDrawable(R.drawable.bg_pill),null));
        b.setTextColor(Color.WHITE); b.setTextSize(16);b.setText(s);b.setAllCaps(false);
        b.setPadding(dp(18),dp(8),dp(18),dp(8));b.setMinHeight(dp(50));
        if(icon!=0)b.setCompoundDrawablesWithIntrinsicBounds(icon,0,0,0);
        b.setOnClickListener(click);p.addView(b,-1,-2);return b;
    }
    EditText field(ViewGroup p,String hint,boolean decimal){
        EditText e=new EditText(this);e.setSingleLine();e.setHint(hint);e.setTextColor(INK);
        if(decimal)e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        p.addView(e,-1,-2);return e;
    }
    void tasks(){tasksInto(body);}
    void tasksInto(ViewGroup container){
        try(Cursor c=db.query("SELECT t.id,t.title,t.mode,t.hint,count(r.id) FROM tasks t LEFT JOIN results r ON r.task=t.id GROUP BY t.id ORDER BY t.id>3 DESC, t.id DESC")){
            while(c.moveToNext()){
                long id=c.getLong(0);String title=c.getString(1),mode=c.getString(2),hint=c.getString(3);
                LinearLayout box=card(container,0xff1e2025);
                text(box,label(mode)+"   /   "+c.getInt(4)+" 次练习",13,TEAL,true);
                text(box,title,20,INK,true);text(box,hint,14,MUTED,false);
                button(box,"开始估测",0,v->startActivity(new Intent(this,MeasureActivity.class)
                    .putExtra("task",id).putExtra("title",title).putExtra("mode",mode).putExtra("hint",hint)));
            }
        }
    }
}
