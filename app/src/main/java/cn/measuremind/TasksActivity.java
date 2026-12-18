package cn.measuremind;

import android.os.Bundle;
import android.widget.LinearLayout;

public class TasksActivity extends BaseScreen {
    private LinearLayout list;
    protected void onCreate(Bundle state){
        super.onCreate(state);
        page("探究任务","选一道题，估测后再揭晓测量结果。");
        list=new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        body.addView(list,-1,-2);
    }
    protected void onResume(){
        super.onResume();
        list.removeAllViews();
        tasksInto(list);
    }
}
