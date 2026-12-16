package cn.measuremind;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import com.google.ar.core.*;
import java.util.ArrayList;
import java.util.Locale;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public final class ArActivity extends Activity implements GLSurfaceView.Renderer {
    private final BackgroundRenderer background = new BackgroundRenderer();
    private final ArrayList<Anchor> anchors = new ArrayList<>();
    private final float[] view = new float[16], projection = new float[16], vp = new float[16];
    private Session session;
    private GLSurfaceView surface;
    private Overlay overlay;
    private TextView guide;
    private Button add, undo, accept;
    private String mode;
    private boolean area, angle, installing, pendingAdd;
    private volatile boolean running;
    private int width, height;
    private double reading;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        mode = getIntent().getStringExtra("mode");
        area = "area".equals(mode);
        angle = "angle".equals(mode);
        FrameLayout root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        surface = new GLSurfaceView(this);
        surface.setEGLContextClientVersion(2);
        surface.setPreserveEGLContextOnPause(true);
        surface.setRenderer(this);
        root.addView(surface);
        root.addView(overlay = new Overlay());
        guide = new TextView(this);
        guide.setGravity(Gravity.CENTER);
        guide.setTextColor(0xffffffff);
        guide.setBackgroundColor(0xc0152830);
        guide.setTextSize(18);
        guide.setPadding(12, 40, 12, 32);
        guide.setText("正在启动 AR 相机");
        root.addView(guide, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(0xda152830);
        bar.setPadding(16, 28, 16, 44);
        undo = button(bar, "撤销", v -> surface.queueEvent(() -> {
            if (!anchors.isEmpty()) anchors.remove(anchors.size() - 1).detach();
        }));
        add = button(bar, "添加点", v -> surface.queueEvent(() -> pendingAdd = true));
        accept = button(bar, "采用读数", v -> {
            setResult(RESULT_OK, new Intent().putExtra("value", reading));
            finish();
        });
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);
    }

    private Button button(LinearLayout bar, String text, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(text);
        b.setPadding(0, 0, 0, 0);
        b.setEnabled(false);
        b.setOnClickListener(action);
        bar.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        return b;
    }

    @Override protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
            return;
        }
        try {
            if (session == null) {
                if (ArCoreApk.getInstance().requestInstall(this, !installing)
                        == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                    installing = true;
                    return;
                }
                session = new Session(this);
            }
            session.resume();
            surface.queueEvent(() -> running = true);
            surface.onResume();
        } catch (Exception e) {
            fail("无法启动 AR，请检查设备兼容性、AR 服务和相机占用情况");
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (grants.length == 0 || grants[0] != PackageManager.PERMISSION_GRANTED)
            fail("AR 测量需要相机权限，请在设置中允许访问相机");
    }

    private void fail(String message) {
        if (isFinishing()) return;
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        finish();
    }

    @Override protected void onPause() {
        surface.onPause();
        running = false;
        if (session != null) session.pause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (session != null) session.close();
        super.onDestroy();
    }

    @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        background.createOnGlThread();
    }

    @Override public void onSurfaceChanged(GL10 gl, int w, int h) {
        GLES20.glViewport(0, 0, width = w, height = h);
    }

    @Override public void onDrawFrame(GL10 gl) {
        if (!running) return;
        try {
            session.setCameraTextureName(background.getTextureId());
            session.setDisplayGeometry(getWindowManager().getDefaultDisplay().getRotation(), width, height);
            Frame frame = session.update();
            background.draw(frame);
            Camera camera = frame.getCamera();
            boolean tracked = camera.getTrackingState() == TrackingState.TRACKING;
            for (Anchor a : anchors) tracked &= a.getTrackingState() == TrackingState.TRACKING;
            HitResult target = null;
            if (tracked && (area || anchors.size() < (angle ? 3 : 2))) {
                for (HitResult hit : frame.hitTest(width / 2f, height / 2f)) {
                    Trackable t = hit.getTrackable();
                    if (t instanceof Plane && t.getTrackingState() == TrackingState.TRACKING
                            && ((Plane) t).isPoseInPolygon(hit.getHitPose())) {
                        target = hit;
                        break;
                    }
                }
            }
            if (pendingAdd && target != null) anchors.add(target.createAnchor());
            pendingAdd = false;
            ArrayList<float[]> points = new ArrayList<>();
            if (tracked) {
                camera.getViewMatrix(view, 0);
                camera.getProjectionMatrix(projection, 0, .05f, 100f);
                Matrix.multiplyMM(vp, 0, projection, 0, view, 0);
                for (Anchor a : anchors) points.add(a.getPose().getTranslation());
            }
            double value = Geometry.value(mode, points);
            for (int i = 0; i < points.size(); i++) points.set(i, Geometry.toClip(vp, points.get(i)));
            int count = anchors.size();
            boolean ready = target != null && (area || count < (angle ? 3 : 2));
            runOnUiThread(() -> show(points, count, ready, value));
        } catch (Exception e) {
            running = false;
            runOnUiThread(() -> fail("相机或 AR 跟踪中断，请重新进入测量"));
        }
    }

    private void show(ArrayList<float[]> clips, int n, boolean ready, double value) {
        reading = value;
        undo.setEnabled(n > 0);
        add.setEnabled(ready);
        accept.setEnabled(value > 0 && Double.isFinite(value));
        String instruction;
        if (clips.size() < n) instruction = "请移回已选点附近，或撤销后重选";
        else if (!area && n == (angle ? 3 : 2)) instruction = "确认读数或撤销重选";
        else if (!ready) instruction = "缓慢移动手机，让准星对准有纹理的平面";
        else if (area) instruction = "沿同一平面依次选取角点，至少选 3 点";
        else if (angle) instruction = new String[]{"选取第一条边上的点", "选取角的顶点", "选取另一条边上的点"}[n];
        else instruction = n == 0 ? "选取起点" : "选取终点";
        String label = accept.isEnabled()
                ? String.format(Locale.CHINA, area ? "%.3f m²" : angle ? "%.1f°" : "%.3f m", value)
                : "已选 " + n + " 点";
        String text = label + "\n" + instruction;
        if (!text.contentEquals(guide.getText())) guide.setText(text);
        overlay.clips = clips;
        overlay.invalidate();
    }

    private final class Overlay extends View {
        final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float dp = getResources().getDisplayMetrics().density;
        ArrayList<float[]> clips = new ArrayList<>();

        Overlay() { super(ArActivity.this); }

        @Override protected void onDraw(Canvas c) {
            float x = getWidth() / 2f, y = getHeight() / 2f;
            pen.setStrokeWidth(3 * dp);
            pen.setStyle(Paint.Style.FILL);
            pen.setColor(0xffffd461);
            for (int i = 0; i < clips.size(); i++) {
                float[] p = clips.get(i);
                if (p[3] < .05f) continue;
                float px = x * (1 + p[0] / p[3]), py = y * (1 - p[1] / p[3]);
                c.drawCircle(px, py, 6 * dp, pen);
                if (i == 0 && (!area || clips.size() < 3)) continue;
                float[] q = clips.get(i == 0 ? clips.size() - 1 : i - 1);
                if (q[3] >= .05f) c.drawLine(px, py, x * (1 + q[0] / q[3]), y * (1 - q[1] / q[3]), pen);
            }
            pen.setColor(add.isEnabled() ? 0xff32faba : 0xffffffff);
            c.drawCircle(x, y, 3 * dp, pen);
            pen.setStyle(Paint.Style.STROKE);
            c.drawCircle(x, y, 14 * dp, pen);
        }
    }
}
