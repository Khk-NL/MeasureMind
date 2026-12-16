package cn.measuremind;
public class TasksActivity extends BaseScreen {
    protected void onResume(){super.onResume();page("探究任务","选一道题，估测后再揭晓测量结果。");tasks();}
}
