package cn.measuremind;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.widget.*;
import java.text.DateFormat;
import java.util.*;

public class HistoryActivity extends BaseScreen {
    private Spinner spinner;

    protected void onCreate(Bundle state){
        super.onCreate(state);
        page("测量记录","按昵称查看本机记录，最新结果排在前面。");
        List<String> names=new ArrayList<>();names.add("全部同学");
        try(Cursor c=db.query("SELECT DISTINCT student FROM results ORDER BY student")){
            while(c.moveToNext())names.add(c.getString(0));
        }
        spinner=new Spinner(this);
        spinner.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));
        body.addView(spinner,-1,dp(52));
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);
        body.addView(list,-1,-2);
        StringBuilder summary=new StringBuilder();
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> a){}
            public void onItemSelected(AdapterView<?> a,android.view.View v,int index,long id){
                list.removeAllViews();summary.setLength(0);
                String sql="SELECT student,coalesce(title,'自由测量'),r.mode,estimate,value,created,coalesce(source,'') FROM results r LEFT JOIN tasks t ON r.task=t.id WHERE ?='0' OR student=? ORDER BY r.id DESC";
                try(Cursor c=db.query(sql,""+index,names.get(index))){
                    while(c.moveToNext()){
                        String m=c.getString(2);
                        double e=c.getDouble(3),x=c.getDouble(4);
                        String title=c.getString(0)+"  ·  "+c.getString(1);
                        String detail=label(m)+"  "+fmt(x,m)+(e<0?"":String.format(Locale.CHINA,"   偏差 %.1f%%",Classroom.error(e,x)));
                        String date=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(c.getLong(5)))+"  /  "+c.getString(6);
                        gap(list,16);text(list,title,17,INK,true);text(list,detail,16,TEAL,true);
                        if(e>=0)text(list,"估测值   "+fmt(e,m),14,MUTED,false);
                        text(list,date,13,MUTED,false);
                        summary.append(title+"  "+detail+"  "+date+"\n");
                    }
                }
                if(summary.length()==0) text(list,"还没有记录。完成一次测量后再来看看。",15,MUTED,false);
                else button(list,"分享当前记录",R.drawable.ic_share,w->{
                    try{
                        startActivity(Intent.createChooser(
                            new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,summary.toString()),"分享记录"));
                    }catch(ActivityNotFoundException ex){
                        toast("未找到可用于分享的应用");
                    }
                });
            }
        });
        if(state!=null){
            int saved=state.getInt("selected",0);
            if(saved>=0&&saved<names.size()) spinner.setSelection(saved);
        }
    }

    protected void onSaveInstanceState(Bundle b){
        if(spinner!=null) b.putInt("selected",spinner.getSelectedItemPosition());
        super.onSaveInstanceState(b);
    }
}
