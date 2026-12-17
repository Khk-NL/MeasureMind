package cn.measuremind;

import android.content.*;
import android.os.Bundle;
import android.widget.*;
import java.util.Locale;

public class MeasureActivity extends BaseScreen {
    String mode,student,source;
    EditText who,guess;
    double estimate=-1;
    long task;
    protected void onCreate(Bundle state){
        super.onCreate(state);
        task=getIntent().getLongExtra("task",0);
        mode=getIntent().getStringExtra("mode");
        if(state!=null){
            mode=state.getString("mode");student=state.getString("student");
            estimate=state.getDouble("estimate");source=state.getString("source");
        }
        String quick=getIntent().getStringExtra("quick");
        if(quick!=null && java.util.Arrays.asList(MODES).contains(quick)) mode=quick;
        show();
        if(state==null && quick!=null && mode!=null) launch(true);
    }
    protected void onSaveInstanceState(Bundle b){
        b.putString("mode",mode);b.putString("student",student);
        b.putDouble("estimate",estimate);b.putString("source",source);super.onSaveInstanceState(b);
    }
    void show(){
        if(mode==null){
            page("自由测量","选择一个量，再选择测量方式。");
            String[] tips={"AR 可连续连线，照片可测两点距离。","沿同一平面依次标记边界，自动闭合。","标记三个点，第二个点是角的顶点。"};
            for(int i=0;i<3;i++){
                String m=MODES[i]; LinearLayout box=card();
                text(box,tips[i],15,MUTED,false);
                button(box,"测"+NAMES[i]+"    ·    "+unit(m),0,v->startActivity(new Intent(this,MeasureActivity.class).putExtra("mode",m)));
            }
            return;
        }
        page(task==0?"测"+label(mode):getIntent().getStringExtra("title"),
             task==0?"结果会保存在本机。":getIntent().getStringExtra("hint"));
        LinearLayout box=card();
        text(box,task==0?"记录名称":"先估一个数",18,INK,true);
        who=field(box,"昵称或组名",false);
        who.setText(student==null?getSharedPreferences("local",0).getString("name","同学"):student);
        if(task!=0){
            guess=field(box,"估测值（"+unit(mode)+"）",true);
            if(estimate>0)guess.setText(String.format(Locale.US,"%.2f",estimate*scale(mode)));
        }
        LinearLayout options=card();
        text(options,"选择测量方式",18,INK,true);
        button(options,"相机测量",R.drawable.ic_precise,v->launch(true));
        text(options,"无 AR 服务时自动切换平面拍照。AR 模式使用 Google Play AR 服务，适用 Google 隐私政策。",13,MUTED,false);
        button(options,"从照片测量",0,v->launch(false));
        text(options,"选择正对物体的照片。测长度或面积时，照片里需有同平面、已知长度的参照物。",13,MUTED,false);
    }
    void launch(boolean ar){
        student=who.getText().toString().trim();
        if(student.isEmpty()){who.setError("请输入昵称");return;}
        if(task!=0){
            try{estimate=Double.parseDouble(guess.getText().toString())/scale(mode);}
            catch(NumberFormatException e){estimate=-1;}
            if(!Double.isFinite(estimate)||estimate<=0||("angle".equals(mode)&&estimate>180)){
                guess.setError("请检查估测值和单位");return;
            }
        }
        getSharedPreferences("local",0).edit().putString("name",student).apply();
        source=ar?"AR":"照片";
        startActivityForResult(new Intent(this,ar?ArActivity.class:PhotoActivity.class).putExtra("mode",mode),1);
    }
    protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        if(req==1 && data!=null && data.getBooleanExtra("capture",false)){
            source="拍照";
            toast("AR 服务不可用，已切换平面拍照。正对物体拍摄，测长度或面积请把尺子放在旁边。");
            startActivityForResult(new Intent(this,PhotoActivity.class).putExtra("mode",mode).putExtra("capture",true),1);
            return;
        }
        if(req==1 && data!=null && data.hasExtra("arError")){
            source="AR";
            new android.app.AlertDialog.Builder(this).setTitle("暂时无法使用 AR")
                .setMessage(data.getStringExtra("arError"))
                .setPositiveButton("重试",(dialog,id)->launch(true))
                .setNegativeButton("照片测量",(dialog,id)->launch(false))
                .setNeutralButton("返回",null).show();
            return;
        }
        if(result!=RESULT_OK||req!=1||data==null)return;
        double value=data.getDoubleExtra("value",0);
        if(!Double.isFinite(value)||value<=0){toast("没有得到有效结果");return;}
        db.exec("INSERT INTO results(task,student,mode,estimate,value,created,source) VALUES(?,?,?,?,?,?,?)",
            task,student,mode,estimate,value,System.currentTimeMillis(),source);
        page("已记录",student+"  /  "+source+"测量");
        LinearLayout box=card();
        text(box,"测量值",14,MUTED,true);
        text(box,fmt(value,mode),30,TEAL,true);
        if(task!=0){
            double err=Classroom.error(estimate,value);
            text(box,"你的估测    "+fmt(estimate,mode),16,INK,false);
            text(box,String.format(Locale.CHINA,"相对偏差    %.1f%%",err),18,TEAL,true);
            text(box,err<5?"偏差不到 5%。":
                (estimate>value?"估大了 ":"估小了 ")+fmt(Math.abs(estimate-value),mode)+"。",15,MUTED,false);
        }
        button(box,"再测一次",R.drawable.ic_add,v->{estimate=-1;show();if(task==0)launch(!"照片".equals(source));});
        button(box,"查看记录",R.drawable.ic_check,v->{go(HistoryActivity.class);finish();});
    }
}
