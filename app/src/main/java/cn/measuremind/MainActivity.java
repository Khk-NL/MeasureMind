package cn.measuremind;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

public class MainActivity extends BaseScreen {
    protected void onCreate(android.os.Bundle state){
        super.onCreate(state);
        page("实景测量","实时三维测量需要 ARCore，照片测量可独立使用");
        LinearLayout hero=card(TEAL);
        text(hero,"连续测距     ↗",24,0xff101114,true);
        text(hero,"逐段读数，自动累加",14,0xff493c16,false);
        hero.addView(new View(this){
            final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
            protected void onDraw(Canvas c){
                pen.setColor(0xff101114);
                pen.setStrokeWidth(dp(2));
                for(int i=0;i<=40;i++){
                    float x=dp(1)+(getWidth()-dp(2))*i/40f;
                    int h=i%10==0?36:i%5==0?24:12;
                    c.drawLine(x,getHeight()-dp(h),x,getHeight(),pen);
                }
            }
        },-1,dp(62));
        hero.setOnClickListener(v->quick("length"));
        gap(body,12);
        LinearLayout pair=new LinearLayout(this);
        body.addView(pair,-1,-2);
        tile(pair,"∠","测角度","angle");
        pair.addView(new Space(this),dp(12),1);
        tile(pair,"▱","平面面积","area");
        LinearLayout tools=card();
        row(tools,"更多测量方式  ·  照片",MeasureActivity.class);
        row(tools,"测量记录",HistoryActivity.class);
        LinearLayout learn=card();
        row(learn,"估测挑战",TasksActivity.class);
        row(learn,"课堂管理",TeacherActivity.class);
        gap(body,14);
        text(body,"关于量知与开源许可",13,MUTED,false).setOnClickListener(v->
            new AlertDialog.Builder(this).setTitle("量知").setMessage(license()).setPositiveButton("知道了",null).show());
    }
    void quick(String mode){
        startActivity(new Intent(this,MeasureActivity.class).putExtra("quick",mode));
    }
    void tile(LinearLayout pair,String symbol,String name,String mode){
        LinearLayout tile=new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(18),dp(8),dp(18),dp(14));
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(0xff1e2025);
        bg.setCornerRadius(dp(22));
        tile.setBackground(bg);
        text(tile,symbol,30,TEAL,true);
        text(tile,name,17,INK,true);
        tile.setOnClickListener(v->quick(mode));
        pair.addView(tile,new LinearLayout.LayoutParams(0,-2,1));
    }
    void row(LinearLayout box,String name,Class<?> screen){
        LinearLayout line=new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(dp(50));
        box.addView(line,-1,-2);
        text(line,name,16,INK,false).setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        text(line,"›",22,MUTED,false).setLayoutParams(new LinearLayout.LayoutParams(-2,-2));
        line.setOnClickListener(v->go(screen));
    }
    String license(){
        try(java.util.Scanner s=new java.util.Scanner(getAssets().open("pixel-license.txt"),"UTF-8")){
            return "测量结果仅供学习。数据保存在本机。\n\nAR 模式使用 Google Play Services for AR，由 Google 提供并按其隐私政策处理相关数据。\nhttps://policies.google.com/privacy\n\nPixel Measure\n"+s.useDelimiter("\\A").next();
        }catch(Exception e){return "Pixel Measure · MIT · Yaakov Trout";}
    }
}
