package cn.measuremind;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.hardware.display.DisplayManager;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.os.Build;
import android.os.Bundle;
import android.view.Display;
import android.view.Gravity;
import android.view.Surface;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.*;
import com.google.ar.core.*;
import com.google.ar.core.exceptions.*;
import java.util.ArrayList;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public final class ArActivity extends Activity implements GLSurfaceView.Renderer, DisplayManager.DisplayListener {
    static final int RESULT_FALLBACK_PHOTO = RESULT_FIRST_USER;

    private final BackgroundRenderer background = new BackgroundRenderer();
    private final ArrayList<Anchor> anchors = new ArrayList<>();
    private final float[] view = new float[16], projection = new float[16], vp = new float[16];
    private DisplayManager displayManager;
    private Session session;
    private GLSurfaceView surface;
    private Overlay overlay;
    private TextView guide;
    private LinearLayout bar;
    private Button add, undo, accept;
    private AlertDialog errorDialog;
    private String mode;
    private boolean area, angle, installing, pendingAdd, surfaceResumed, permissionRequested;
    private volatile boolean running, viewportDirty = true;
    private volatile int displayRotation;
    private int width, height;
    private double reading;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        mode = getIntent().getStringExtra("mode");
        if (mode == null) mode = "length";
        area = "area".equals(mode);
        angle = "angle".equals(mode);
        displayManager = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        displayRotation = currentDisplayRotation();
        float dp = getResources().getDisplayMetrics().density;

        FrameLayout root = new FrameLayout(this);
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
        guide.setPadding(Math.round(12 * dp), Math.round(14 * dp), Math.round(12 * dp), Math.round(14 * dp));
        guide.setText("正在启动 AR 相机");
        root.addView(guide, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        bar = new LinearLayout(this);
        bar.setBackgroundColor(0xda152830);
        bar.setPadding(Math.round(12 * dp), Math.round(12 * dp), Math.round(12 * dp), Math.round(16 * dp));
        undo = button(bar, "撤销", v -> {
            accept.setEnabled(false);
            reading = 0;
            surface.queueEvent(() -> {
                if (!anchors.isEmpty()) anchors.remove(anchors.size() - 1).detach();
            });
        });
        add = button(bar, "添加点", v -> surface.queueEvent(() -> pendingAdd = true));
        accept = button(bar, "采用读数", v -> {
            if (reading > 0 && Double.isFinite(reading)) {
                setResult(RESULT_OK, new Intent().putExtra("value", reading));
                finish();
            }
        });
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        root.setOnApplyWindowInsetsListener((v, i) -> {
            int l, t, r, b;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets in = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                l = in.left; t = in.top; r = in.right; b = in.bottom;
            } else {
                l = i.getSystemWindowInsetLeft(); t = i.getSystemWindowInsetTop();
                r = i.getSystemWindowInsetRight(); b = i.getSystemWindowInsetBottom();
            }
            guide.setPadding(Math.round(12 * dp) + l, Math.round(14 * dp) + t, Math.round(12 * dp) + r, Math.round(14 * dp));
            bar.setPadding(Math.round(12 * dp) + l, Math.round(12 * dp), Math.round(12 * dp) + r, Math.round(16 * dp) + b);
            return i;
        });

        setContentView(root);
        root.requestApplyInsets();
        applyDarkTopBarContrast();
    }

    private void applyDarkTopBarContrast() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) c.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
        } else {
            View decor = getWindow().getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
    }

    @SuppressWarnings("deprecation")
    private int currentDisplayRotation() {
        if (Build.VERSION.SDK_INT >= 30) {
            Display d = getDisplay();
            return d != null ? d.getRotation() : Surface.ROTATION_0;
        }
        Display d = getWindowManager().getDefaultDisplay();
        return d != null ? d.getRotation() : Surface.ROTATION_0;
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
        if (isFinishing() || errorDialog != null) return;
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            offerFallback("当前设备没有可用相机，无法启动 AR 测量。");
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            if (!permissionRequested) {
                permissionRequested = true;
                requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
            }
            return;
        }
        if (displayManager != null) displayManager.registerDisplayListener(this, null);
        displayRotation = currentDisplayRotation();
        viewportDirty = true;
        try {
            if (session == null) {
                if (ArCoreApk.getInstance().requestInstall(this, !installing)
                        == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                    installing = true;
                    return;
                }
                session = new Session(this);
                Config config = session.getConfig();
                config.setFocusMode(Config.FocusMode.AUTO);
                config.setPlaneFindingMode(Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL);
                try {
                    session.configure(config);
                } catch (UnsupportedConfigurationException ignored) {
                    // Fall back to default session configuration when AUTO focus is unavailable.
                }
            }
            session.resume();
            surface.onResume();
            surfaceResumed = true;
            surface.queueEvent(() -> {
                viewportDirty = true;
                running = true;
            });
        } catch (UnavailableDeviceNotCompatibleException e) {
            offerFallback("当前设备或系统（如 Android 17 暂未适配）不支持 Google Play AR 服务。");
        } catch (UnavailableArcoreNotInstalledException | UnavailableUserDeclinedInstallationException e) {
            offerFallback("本机未安装 Google Play AR 服务，暂时无法使用 AR 模式。");
        } catch (UnavailableApkTooOldException e) {
            offerFallback("当前系统的 Google Play AR 服务版本过低，请更新后再试。");
        } catch (UnavailableSdkTooOldException e) {
            offerFallback("应用的 AR 组件版本过低，请更新应用后再试。");
        } catch (CameraNotAvailableException | SecurityException e) {
            offerFallback("相机暂时不可用或权限不足，请检查是否被其他应用占用。");
        } catch (Throwable e) {
            offerFallback("AR 组件启动失败，可能与当前系统版本或设备环境不兼容。");
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (grants.length == 0 || grants[0] != PackageManager.PERMISSION_GRANTED) {
            offerFallback("AR 测量需要相机权限，请在系统设置中允许访问相机。");
        }
    }

    private void offerFallback(String reason) {
        if (isFinishing() || isDestroyed() || errorDialog != null) return;
        running = false;
        errorDialog = new AlertDialog.Builder(this)
                .setTitle("无法启动 AR 测量")
                .setMessage(reason + "\n\n你可以直接改用「从照片测量」，无需依赖 Google Play AR 服务。")
                .setPositiveButton("改用照片测量", (d, w) -> {
                    setResult(RESULT_FALLBACK_PHOTO);
                    finish();
                })
                .setNegativeButton("返回", (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
    }

    @Override protected void onPause() {
        if (displayManager != null) displayManager.unregisterDisplayListener(this);
        running = false;
        if (surfaceResumed) {
            surface.onPause();
            surfaceResumed = false;
        }
        if (session != null) session.pause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (errorDialog != null) {
            errorDialog.dismiss();
            errorDialog = null;
        }
        for (Anchor a : anchors) {
            try { a.detach(); } catch (Throwable ignored) {}
        }
        anchors.clear();
        if (session != null) {
            try { session.close(); } catch (Throwable ignored) {}
            session = null;
        }
        super.onDestroy();
    }

    @Override public void onDisplayAdded(int displayId) {}
    @Override public void onDisplayRemoved(int displayId) {}
    @Override public void onDisplayChanged(int displayId) {
        displayRotation = currentDisplayRotation();
        viewportDirty = true;
    }

    @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES20.glClearColor(0.08f, 0.16f, 0.19f, 1f);
        background.createOnGlThread();
        viewportDirty = true;
    }

    @Override public void onSurfaceChanged(GL10 gl, int w, int h) {
        GLES20.glViewport(0, 0, width = w, height = h);
        viewportDirty = true;
    }

    @Override public void onDrawFrame(GL10 gl) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        if (!running || session == null || width <= 0 || height <= 0 || background.getTextureId() < 0) return;
        try {
            if (viewportDirty) {
                session.setDisplayGeometry(displayRotation, width, height);
                viewportDirty = false;
            }
            session.setCameraTextureName(background.getTextureId());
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
            if (pendingAdd && target != null) {
                float[] hitPos = target.getHitPose().getTranslation();
                boolean distinct = anchors.isEmpty()
                        || Geometry.distance(anchors.get(anchors.size() - 1).getPose().getTranslation(), hitPos) >= 0.005f;
                if (distinct) anchors.add(target.createAnchor());
            }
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
        } catch (Throwable e) {
            running = false;
            runOnUiThread(() -> offerFallback("相机或 AR 跟踪中断，请重试或改用照片测量。"));
        }
    }

    private void show(ArrayList<float[]> clips, int n, boolean ready, double value) {
        if (isFinishing() || isDestroyed()) return;
        reading = value;
        undo.setEnabled(n > 0);
        add.setEnabled(ready);
        accept.setEnabled(value > 0 && Double.isFinite(value));
        String instruction;
        if (clips.size() < n) instruction = "请移回已选点附近，或撤销后重选";
        else if (!area && n == (angle ? 3 : 2)) instruction = "确认读数或撤销重选";
        else if (!ready) instruction = "缓慢移动手机，让准星对准有纹理的平面";
        else if (area) instruction = "沿同一平面依次选取角点，至少选 3 点";
        else if (angle) instruction = new String[]{"选取第一条边上的点", "选取角的顶点", "选取另一条边上的点"}[Math.min(n, 2)];
        else instruction = n == 0 ? "选取起点" : "选取终点";
        String label = accept.isEnabled() ? BaseScreen.fmt(value, mode) : "已选 " + n + " 点";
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
                if (p[3] >= .05f) {
                    c.drawCircle(x * (1 + p[0] / p[3]), y * (1 - p[1] / p[3]), 6 * dp, pen);
                }
                if (i == 0 && (!area || clips.size() < 3)) continue;
                float[] q = clips.get(i == 0 ? clips.size() - 1 : i - 1);
                float[][] seg = Geometry.clipSegment(p, q, .05f);
                if (seg != null) {
                    float[] a = seg[0], b = seg[1];
                    c.drawLine(x * (1 + a[0] / a[3]), y * (1 - a[1] / a[3]),
                            x * (1 + b[0] / b[3]), y * (1 - b[1] / b[3]), pen);
                }
            }
            pen.setColor(add.isEnabled() ? 0xff32faba : 0xffffffff);
            c.drawCircle(x, y, 3 * dp, pen);
            pen.setStyle(Paint.Style.STROKE);
            c.drawCircle(x, y, 14 * dp, pen);
        }
    }
}
