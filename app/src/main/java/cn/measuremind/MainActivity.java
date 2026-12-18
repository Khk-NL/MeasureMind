package cn.measuremind;

import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.*;

public class MainActivity extends BaseScreen {
    protected void onCreate(Bundle state){
        super.onCreate(state);
        page("身边的数学","先猜一猜，再用镜头验证。");
        LinearLayout hero=card(0xff104d43);
        text(hero,"01    /    测量工具",13,LIME,true);
        text(hero,"用镜头量一量",24,Color.WHITE,true);
        text(hero,"长度  ·  面积  ·  角度",15,0xffdbeee5,false);
        Button b=button(hero,"自由测量   →",0,v->go(MeasureActivity.class));
        b.getBackground().mutate().setTint(LIME); b.setTextColor(INK);
        LinearLayout learn=card();
        text(learn,"02    /    探究任务",13,TEAL,true);
        text(learn,"你的估测有多准？",20,INK,true);
        button(learn,"选择任务",R.drawable.ic_precise,v->go(TasksActivity.class));
        LinearLayout more=card();
        text(more,"课堂空间",18,INK,true);
        button(more,"测量记录",0,v->go(HistoryActivity.class));
        button(more,"教师管理",0,v->go(TeacherActivity.class));
        text(body,"关于量知与开源许可",13,MUTED,false).setOnClickListener(v->
            new AlertDialog.Builder(this).setTitle("量知 1.0").setMessage(license()).setPositiveButton("知道了",null).show());
    }
    String license(){
        try(java.util.Scanner s=new java.util.Scanner(getAssets().open("pixel-license.txt"),"UTF-8")){
            String text=s.useDelimiter("\\A").hasNext()?s.next():"";
            return "测量结果仅供学习。数据保存在本机。\n\nAR 模式使用 Google Play Services for AR，由 Google 提供并按其隐私政策处理相关数据。\nhttps://policies.google.com/privacy\n\nPixel Measure\n"+text;
        }catch(Exception e){return "Pixel Measure · MIT · Yaakov Trout";}
    }
}
