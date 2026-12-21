package cn.measuremind;

import android.database.Cursor;
import android.os.Bundle;
import android.widget.*;
import java.util.Locale;

public class TeacherActivity extends BaseScreen {
    private EditText title, hint;
    private Spinner type;
    private LinearLayout reportList;

    protected void onCreate(Bundle state){
        super.onCreate(state);
        page("教师管理","在本机布置任务，学生轮流输入昵称完成练习。");
        LinearLayout box=card();
        text(box,"新建任务",18,INK,true);
        title=field(box,"任务名称",false);
        hint=field(box,"说明测什么、怎样取点",false);
        type=new Spinner(this);
        type.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,NAMES));
        box.addView(type,-1,dp(52));
        if(state!=null){
            title.setText(state.getString("title",""));
            hint.setText(state.getString("hint",""));
            type.setSelection(state.getInt("type",0));
        }
        button(box,"发布到本机",R.drawable.ic_add,v->{
            String t=title.getText().toString().trim(),h=hint.getText().toString().trim();
            if(t.isEmpty()||h.isEmpty()){toast("请填写任务名称和说明");return;}
            db.exec("INSERT INTO tasks(title,mode,hint) VALUES(?,?,?)",t,MODES[type.getSelectedItemPosition()],h);
            title.setText(""); hint.setText("");
            toast("已发布"); go(TasksActivity.class);
        });
        LinearLayout report=card();
        text(report,"任务表现",18,INK,true);
        text(report,"相对偏差 = 估测与测量差值的绝对值 ÷ 测量值",13,MUTED,false);
        reportList=new LinearLayout(this);
        reportList.setOrientation(LinearLayout.VERTICAL);
        report.addView(reportList,-1,-2);
        button(report,"查看个人明细",0,v->go(HistoryActivity.class));
    }

    protected void onResume(){
        super.onResume();
        reportList.removeAllViews();
        try(Cursor c=db.query("SELECT title,count(DISTINCT student),count(r.id),avg(CASE WHEN r.value>0 AND r.estimate>=0 THEN abs(r.estimate-r.value)*100.0/r.value END) FROM tasks t LEFT JOIN results r ON t.id=r.task GROUP BY t.id ORDER BY t.id DESC")){
            while(c.moveToNext()){
                gap(reportList,10);text(reportList,c.getString(0),16,INK,true);
                text(reportList,c.isNull(3)?"尚无练习":String.format(Locale.CHINA,"%d 人  ·  %d 次  ·  平均偏差 %.1f%%",c.getInt(1),c.getInt(2),c.getDouble(3)),14,TEAL,false);
            }
        }
    }

    protected void onSaveInstanceState(Bundle b){
        if(title!=null) b.putString("title",title.getText().toString());
        if(hint!=null) b.putString("hint",hint.getText().toString());
        if(type!=null) b.putInt("type",type.getSelectedItemPosition());
        super.onSaveInstanceState(b);
    }
}
