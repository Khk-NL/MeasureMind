package cn.measuremind;

import android.content.*;
import android.os.Bundle;
import android.widget.*;
import com.google.ar.core.ArCoreApk;
import java.util.Locale;

public class MeasureActivity extends BaseScreen {
    String mode,student,source,draftGuess;
    EditText who,guess;
    TextView arHint;
    double estimate=-1, recordedValue=-1;
    long task;
    protected void onCreate(Bundle state){
        super.onCreate(state);
        task=getIntent().getLongExtra("task",0);
        mode=getIntent().getStringExtra("mode");
        if(state!=null){
            mode=state.getString("mode");student=state.getString("student");
            estimate=state.getDouble("estimate",-1);source=state.getString("source");
            draftGuess=state.getString("draftGuess");
            recordedValue=state.getDouble("recordedValue",-1);
        }
        String quick=getIntent().getStringExtra("quick");
        if(quick!=null && java.util.Arrays.asList(MODES).contains(quick)) mode=quick;
        if(recordedValue>0) showResult(recordedValue); else show();
        if(state==null && quick!=null && mode!=null) launch(true);
    }
    protected void onSaveInstanceState(Bundle b){
        if(who!=null) student=who.getText().toString();
        if(guess!=null) draftGuess=guess.getText().toString();
        b.putString("mode",mode);b.putString("student",student);
        b.putDouble("estimate",estimate);b.putString("source",source);
        b.putString("draftGuess",draftGuess);
        b.putDouble("recordedValue",recordedValue);
        super.onSaveInstanceState(b);
    }
    void show(){
        recordedValue=-1;
        who=null; guess=null; arHint=null;
        if(mode==null){
            page("自由测量","选择一个量，再选择测量方式。");
            String[] tips={"AR 可连续连线，照片可标定后连线。","沿同一平面依次标记边界，自动闭合。","标记三个点，第二个点是角的顶点。"};
            for(int i=0;i<3;i++){
                String m=MODES[i]; LinearLayout box=card();
                text(box,tips[i],15,MUTED,false);
                button(box,"测"+NAMES[i]+"    ·    "+unit(m),0,v->startActivity(new Intent(this,MeasureActivity.class).putExtra("mode",m)));
            }
            return;
        }
        String title=getIntent().getStringExtra("title");
        String hint=getIntent().getStringExtra("hint");
        page(task==0||title==null?"测"+label(mode):title,
             task==0||hint==null?"结果会保存在本机。":hint);
        LinearLayout box=card();
        text(box,task==0?"记录名称":"先估一个数",18,INK,true);
        who=field(box,"昵称或组名",false);
        who.setText(student==null?getSharedPreferences("local",0).getString("name","同学"):student);
        if(task!=0){
            guess=field(box,"估测值（"+unit(mode)+"）",true);
            if(draftGuess!=null) guess.setText(draftGuess);
            else if(estimate>0) guess.setText(String.format(Locale.US,"%.2f",estimate*scale(mode)));
        }
        LinearLayout options=card();
        text(options,"选择测量方式",18,INK,true);
        button(options,"AR 实景测量",R.drawable.ic_precise,v->launch(true));
        arHint=text(options,"在光线充足、有纹理的平面上缓慢移动手机。AR 模式使用 Google Play AR 服务，适用 Google 隐私政策。",13,MUTED,false);
        checkArAvailability();
        button(options,"从照片测量",0,v->launch(false));
        text(options,"选择正对物体的照片。测长度或面积时，照片里需有同平面、已知长度的参照物。",13,MUTED,false);
    }
    void checkArAvailability(){
        TextView hintView=arHint;
        if(hintView==null) return;
        try{
            ArCoreApk.getInstance().checkAvailabilityAsync(this,availability->{
                if(isFinishing()||isDestroyed()||arHint!=hintView) return;
                if(availability.isUnsupported()){
                    hintView.setText("当前设备或系统暂不支持 Google Play AR 服务，推荐直接使用下方「从照片测量」。");
                }else if(availability==ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED
                        ||availability==ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD){
                    hintView.setText("本机尚未安装或需更新 Google Play AR 服务；若无法安装，可直接改用下方「从照片测量」。");
                }
            });
        }catch(Throwable ignored){
            hintView.setText("AR 组件检测失败（可能与当前系统版本不兼容），推荐直接使用下方「从照片测量」。");
        }
    }
    void launch(boolean ar){
        student=who.getText().toString().trim();
        if(student.isEmpty()){who.setError("请输入昵称");return;}
        if(task!=0){
            draftGuess=guess.getText().toString().trim();
            try{estimate=Double.parseDouble(draftGuess.replace(',','.'))/scale(mode);}
            catch(NumberFormatException e){estimate=-1;}
            if(!Double.isFinite(estimate)||estimate<=0||("angle".equals(mode)&&estimate>180)){
                guess.setError("请检查估测值和单位");return;
            }
        }
        getSharedPreferences("local",0).edit().putString("name",student).apply();
        source=ar?"AR":"照片";
        startActivityForResult(new Intent(this,ar?ArActivity.class:PhotoActivity.class).putExtra("mode",mode),1);
    }
    private void serviceGuide(String reason){
        boolean unsupported=reason.equals("UNSUPPORTED_DEVICE_NOT_CAPABLE") ||
            reason.equals("UnavailableDeviceNotCompatibleException");
        String title=unsupported?"当前设备不支持 ARCore":"实时三维测量需要 AR 服务";
        String info=unsupported?"安装服务也可能无法使用。请先在「Android（中国大陆）」名单中核对机型。":
            "请在手机自带的应用商店搜索 ARCore，安装或更新 Google LLC 提供的 Google Play Services for AR。也可搜索「面向 AR 的 Google Play 服务」。安装后返回这里重试。";
        String[] actions=unsupported?new String[]{"查看支持机型（中国大陆）"}:
            new String[]{"在应用商店搜索 ARCore","复制英文服务名","查看支持机型（中国大陆）"};
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this)
            .setTitle(title).setMessage(info+"\n\n"+android.os.Build.MODEL+" · "+reason)
            .setPositiveButton("重新检测",(v,i)->launch(true)).setNegativeButton("返回",null).create();
        LinearLayout list=new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(22),0,dp(22),dp(8));
        if(!unsupported){
            for(String pkg:new String[]{"com.bbk.appstore","com.xiaomi.market","com.huawei.appmarket","com.heytap.market","com.oppo.market","com.sec.android.app.samsungapps","com.hihonor.appmarket"}){
                Intent home=getPackageManager().getLaunchIntentForPackage(pkg);
                if(home==null) continue;
                button(list,"打开厂商商店首页",0,v->{
                    try { startActivity(home); }
                    catch(ActivityNotFoundException | SecurityException e){toast("请打开自带商店搜索 ARCore");}
                });
                break;
            }
        }
        for(String action:actions){
            button(list,action,0,v->{
                if(action.equals("复制英文服务名")){
                    getSystemService(ClipboardManager.class).setPrimaryClip(
                        ClipData.newPlainText("ARCore","Google Play Services for AR"));
                    toast("已复制，请粘贴到自带应用商店");
                    return;
                }
                boolean store=action.startsWith("在应用商店");
                String url=store?"market://search?q=ARCore":"https://developers.google.cn/ar/devices?hl=zh-cn";
                Intent view=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url));
                try {
                    startActivity(store?Intent.createChooser(view,"选择手机自带应用商店"):view);
                } catch(ActivityNotFoundException | SecurityException e){
                    toast(store?"请手动打开自带应用商店搜索 ARCore":"没有可用浏览器");
                }
            });
        }
        ScrollView scroll=new ScrollView(this);
        scroll.addView(list);
        dialog.setView(scroll);
        dialog.show();
    }
    protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        if(req==1 && data!=null && data.hasExtra("service")){
            serviceGuide(data.getStringExtra("service"));
            return;
        }
        if(req!=1) return;
        if(result==ArActivity.RESULT_FALLBACK_PHOTO){
            source="照片";
            startActivityForResult(new Intent(this,PhotoActivity.class).putExtra("mode",mode),1);
            return;
        }
        if(result!=RESULT_OK||data==null)return;
        double value=data.getDoubleExtra("value",0);
        if(!Double.isFinite(value)||value<=0){toast("没有得到有效结果");return;}
        if(student==null||student.isEmpty()) student=getSharedPreferences("local",0).getString("name","同学");
        if(source==null) source="测量";
        db.exec("INSERT INTO results(task,student,mode,estimate,value,created,source) VALUES(?,?,?,?,?,?,?)",
            task,student,mode,estimate,value,System.currentTimeMillis(),source);
        recordedValue=value;
        showResult(value);
    }
    void showResult(double value){
        who=null; guess=null; arHint=null;
        page("已记录",(student==null?"同学":student)+"  /  "+(source==null?"":source)+"测量");
        LinearLayout box=card();
        text(box,"测量值",14,MUTED,true);
        text(box,fmt(value,mode),30,TEAL,true);
        if(task!=0&&estimate>0){
            double err=Classroom.error(estimate,value);
            text(box,"你的估测    "+fmt(estimate,mode),16,INK,false);
            text(box,String.format(Locale.CHINA,"相对偏差    %.1f%%",err),18,TEAL,true);
            text(box,err<5?"偏差不到 5%。":
                (estimate>value?"估大了 ":"估小了 ")+fmt(Math.abs(estimate-value),mode)+"。",15,MUTED,false);
        }
        button(box,"再测一次",R.drawable.ic_add,v->{estimate=-1;draftGuess=null;show();if(task==0)launch(!"照片".equals(source));});
        button(box,"查看记录",R.drawable.ic_check,v->{go(HistoryActivity.class);finish();});
    }
}
