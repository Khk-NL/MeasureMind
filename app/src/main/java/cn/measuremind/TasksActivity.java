package cn.measuremind;

import android.os.Bundle;
import android.widget.LinearLayout;

public class TasksActivity extends BaseScreen {
    private LinearLayout list;
    protected void onCreate(Bundle state){
        super.onCreate(state);
        page("估测挑战","先估，再量。看看差了多少。");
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
