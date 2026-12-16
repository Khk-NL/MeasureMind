package cn.measuremind;

import android.database.Cursor;
import android.widget.*;
import java.util.Locale;

public class TeacherActivity extends BaseScreen {
    protected void onResume(){
        super.onResume();
        page("教师管理","在本机布置任务，学生轮流输入昵称完成练习。");
        LinearLayout box=card();
        text(box,"新建任务",18,INK,true);
        EditText title=field(box,"任务名称",false), hint=field(box,"说明测什么、怎样取点",false);
        Spinner type=new Spinner(this);
        type.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,NAMES));
        box.addView(type,-1,dp(52));
        button(box,"发布到本机",R.drawable.ic_add,v->{
            String t=title.getText().toString().trim(),h=hint.getText().toString().trim();
            if(t.isEmpty()||h.isEmpty()){toast("请填写任务名称和说明");return;}
            db.exec("INSERT INTO tasks(title,mode,hint) VALUES(?,?,?)",t,MODES[type.getSelectedItemPosition()],h);
            toast("已发布"); go(TasksActivity.class);
        });
        LinearLayout report=card();
        text(report,"任务表现",18,INK,true);
        text(report,"相对偏差 = 估测与测量差值的绝对值 ÷ 测量值",13,MUTED,false);
        try(Cursor c=db.query("SELECT title,count(DISTINCT student),count(r.id),avg(abs(estimate-value)*100.0/value) FROM tasks t LEFT JOIN results r ON t.id=r.task GROUP BY t.id ORDER BY t.id DESC")){
            while(c.moveToNext()){
                gap(report,10);text(report,c.getString(0),16,INK,true);
                text(report,c.isNull(3)?"尚无练习":String.format(Locale.CHINA,"%d 人  ·  %d 次  ·  平均偏差 %.1f%%",c.getInt(1),c.getInt(2),c.getDouble(3)),14,TEAL,false);
            }
        }
        button(report,"查看个人明细",0,v->go(HistoryActivity.class));
    }
}
