package cn.measuremind;
public class TasksActivity extends BaseScreen {
    protected void onResume(){super.onResume();page("估测挑战","先估，再量。看看差了多少。");tasks();}
}
