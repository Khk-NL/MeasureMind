package cn.measuremind;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.hardware.display.DisplayManager;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Display;
import android.view.Gravity;
import android.view.Surface;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.*;
import com.google.ar.core.*;
import com.google.ar.core.exceptions.*;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public final class ArActivity extends Activity implements GLSurfaceView.Renderer, DisplayManager.DisplayListener {
    static final int RESULT_FALLBACK_PHOTO = RESULT_FIRST_USER;

    private static final int TIER_NONE = 0;
    private static final int TIER_PLANE_POLY = 1;
    private static final int TIER_PLANE_EXT = 2;
    private static final int TIER_DEPTH = 3;
    private static final int TIER_POINT = 4;
    private static final long HIT_HOLD_MS = 250L;
    private static final float MIN_HIT_DIST = 0.12f;
    private static final float MAX_HIT_DIST = 5.0f;

    private final BackgroundRenderer background = new BackgroundRenderer();
    private final ArrayList<Anchor> anchors = new ArrayList<>();
    private final float[] view = new float[16], projection = new float[16], vp = new float[16];
    private DisplayManager displayManager;
    private Session session;
    private Plane lockedPlane;
    private Pose lastHitPose;
    private Plane lastHitPlane;
    private int lastHitTier;
    private long lastHitTimeMs;
    private GLSurfaceView surface;
    private Overlay overlay;
    private TextView guide;
    private LinearLayout bar;
    private Button add, undo, accept;
    private AlertDialog errorDialog;
    private String mode;
    private boolean area, angle, pendingAdd, surfaceResumed, permissionRequested;
    private volatile boolean running, viewportDirty = true;
    private volatile int displayRotation;
    private int width, height;
    private double reading;

    private static final class HitPick {
        final Pose pose;
        final Plane plane;
        final int tier;
        HitPick(Pose pose, Plane plane, int tier) {
            this.pose = pose;
            this.plane = plane;
            this.tier = tier;
        }
    }

    private static final class PlaneOutline {
        final ArrayList<float[]> clips;
        final boolean locked;
        PlaneOutline(ArrayList<float[]> clips, boolean locked) {
            this.clips = clips;
            this.locked = locked;
        }
    }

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
        guide.setBackgroundColor(0xc0101114);
        guide.setTextSize(17);
        guide.setPadding(Math.round(12 * dp), Math.round(14 * dp), Math.round(12 * dp), Math.round(14 * dp));
        guide.setText("正在启动 AR 相机");
        root.addView(guide, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        bar = new LinearLayout(this);
        bar.setBackgroundColor(0xda101114);
        bar.setPadding(Math.round(12 * dp), Math.round(12 * dp), Math.round(12 * dp), Math.round(16 * dp));
        undo = button(bar, "撤销", v -> {
            accept.setEnabled(false);
            reading = 0;
            surface.queueEvent(() -> {
                if (!anchors.isEmpty()) anchors.remove(anchors.size() - 1).detach();
                if (anchors.isEmpty()) lockedPlane = null;
            });
        });
        add = button(bar, "＋", v -> surface.queueEvent(() -> pendingAdd = true));
        accept = button(bar, "完成", v -> {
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
        boolean primary="＋".equals(text);
        b.setTextSize(primary?30:16);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(120);
        bg.setColor(primary?0xffffd454:0xff34363d);
        b.setBackground(bg);
        b.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_enabled},{}},new int[]{primary?0xff101114:0xffffffff,primary?0x66101114:0x66ffffff}));
        b.setPadding(0, 0, 0, 0);
        b.setEnabled(false);
        b.setOnClickListener(action);
        bar.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        return b;
    }

    private void configureSession(Session s) {
        boolean depthOk = s.isDepthModeSupported(Config.DepthMode.AUTOMATIC);
        Config config = s.getConfig();
        config.setFocusMode(Config.FocusMode.AUTO);
        config.setPlaneFindingMode(Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL);
        if (depthOk) config.setDepthMode(Config.DepthMode.AUTOMATIC);
        try {
            s.configure(config);
        } catch (UnsupportedConfigurationException e) {
            Config fallback = s.getConfig();
            fallback.setPlaneFindingMode(Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL);
            if (depthOk) fallback.setDepthMode(Config.DepthMode.AUTOMATIC);
            try {
                s.configure(fallback);
            } catch (UnsupportedConfigurationException ignored) {}
        }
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
                ArCoreApk.Availability status=ArCoreApk.getInstance().checkAvailability(this);
                if(status==ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE ||
                   status==ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED ||
                   status==ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD){
                    serviceHelp(status.name());
                    return;
                }
                session = new Session(this);
                configureSession(session);
            }
            session.resume();
            surface.onResume();
            surfaceResumed = true;
            surface.queueEvent(() -> {
                viewportDirty = true;
                running = true;
            });
        } catch (UnavailableDeviceNotCompatibleException | UnavailableArcoreNotInstalledException |
                 UnavailableApkTooOldException | LinkageError e) {
            serviceHelp(e.getClass().getSimpleName());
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

    private void serviceHelp(String reason){
        setResult(RESULT_CANCELED,new Intent().putExtra("service",reason));
        finish();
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
        pendingAdd = false;
        lastHitPose = null;
        lastHitPlane = null;
        lastHitTier = TIER_NONE;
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
        lockedPlane = null;
        lastHitPose = null;
        lastHitPlane = null;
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

    private static Plane resolvePlane(Plane p) {
        while (p != null && p.getSubsumedBy() != null) p = p.getSubsumedBy();
        return p;
    }

    /**
     * Four-tier hit testing to dramatically improve plane/edge/low-texture picking:
     * L1: Inside a tracked Plane polygon (preferring lockedPlane).
     * L2: Analytic ray-plane intersection on lockedPlane, or extended Plane hit.
     * L3: ARCore DepthPoint hit (when Depth API is active).
     * L4: Oriented feature Point fallback.
     */
    private HitPick findTarget(Frame frame, Camera camera) {
        lockedPlane = resolvePlane(lockedPlane);
        if (lockedPlane != null && lockedPlane.getTrackingState() != TrackingState.TRACKING) {
            lockedPlane = null;
        }

        java.util.List<HitResult> hits = frame.hitTest(width / 2f, height / 2f);
        HitPick l1Locked = null, l1Any = null, l2Ext = null, l3Depth = null, l4Point = null;
        for (HitResult hit : hits) {
            float dist = hit.getDistance();
            if (dist < MIN_HIT_DIST || dist > MAX_HIT_DIST) continue;
            Trackable t = hit.getTrackable();
            if (t.getTrackingState() != TrackingState.TRACKING) continue;
            if (t instanceof Plane) {
                Plane p = resolvePlane((Plane) t);
                if (p == null || p.getTrackingState() != TrackingState.TRACKING) continue;
                boolean inPoly = p.isPoseInPolygon(hit.getHitPose());
                if (inPoly) {
                    if (lockedPlane != null && p.equals(lockedPlane) && l1Locked == null) {
                        l1Locked = new HitPick(hit.getHitPose(), p, TIER_PLANE_POLY);
                    } else if (l1Any == null) {
                        l1Any = new HitPick(hit.getHitPose(), p, TIER_PLANE_POLY);
                    }
                } else if (l2Ext == null) {
                    l2Ext = new HitPick(hit.getHitPose(), p, TIER_PLANE_EXT);
                }
            } else if (t instanceof DepthPoint) {
                if (l3Depth == null) l3Depth = new HitPick(hit.getHitPose(), null, TIER_DEPTH);
            } else if (t instanceof Point) {
                if (l4Point == null && ((Point) t).getOrientationMode() == Point.OrientationMode.ESTIMATED_SURFACE_NORMAL) {
                    l4Point = new HitPick(hit.getHitPose(), null, TIER_POINT);
                }
            }
        }

        // L1 on lockedPlane always wins
        if (l1Locked != null) return l1Locked;

        if (!area && l1Any != null) return l1Any;
        if (!area && l3Depth != null) return l3Depth;

        // L2 analytic intersection on lockedPlane keeps desk edges & book corners coplanar
        if (lockedPlane != null) {
            Pose camPose = camera.getDisplayOrientedPose();
            Pose planePose = lockedPlane.getCenterPose();
            float[] hitPt = Geometry.rayPlaneIntersect(
                    camPose.getTranslation(), camPose.getTransformedAxis(2, -1f),
                    planePose.getTranslation(), planePose.getYAxis(),
                    MIN_HIT_DIST, MAX_HIT_DIST);
            if (hitPt != null) {
                Pose extPose = new Pose(hitPt, planePose.getRotationQuaternion());
                return new HitPick(extPose, lockedPlane, TIER_PLANE_EXT);
            }
        }

        if (area && lockedPlane!=null) return null;
        if (l1Any != null) return l1Any;
        if (l2Ext != null) return l2Ext;
        if (area) return null;
        return l4Point;
    }

    private ArrayList<PlaneOutline> projectPlanes() {
        ArrayList<PlaneOutline> out = new ArrayList<>();
        int count = 0;
        float[] local = new float[3], world = new float[3];
        for (Plane p : session.getAllTrackables(Plane.class)) {
            if (p.getTrackingState() != TrackingState.TRACKING || p.getSubsumedBy() != null) continue;
            FloatBuffer poly = p.getPolygon();
            if (poly == null || poly.limit() < 6) continue;
            Pose center = p.getCenterPose();
            ArrayList<float[]> clips = new ArrayList<>(poly.limit() / 2);
            for (int i = 0; i + 1 < poly.limit(); i += 2) {
                local[0] = poly.get(i);
                local[1] = 0f;
                local[2] = poly.get(i + 1);
                center.transformPoint(local, 0, world, 0);
                clips.add(Geometry.toClip(vp, world));
            }
            out.add(new PlaneOutline(clips, p.equals(lockedPlane)));
            if (++count >= 12) break;
        }
        return out;
    }

    private ArrayList<float[]> projectFeaturePoints(Frame frame) {
        ArrayList<float[]> dots = new ArrayList<>();
        try (PointCloud pc = frame.acquirePointCloud()) {
            FloatBuffer buf = pc.getPoints();
            int n = buf.remaining() / 4;
            int step = Math.max(1, n / 80);
            float[] pt = new float[3];
            for (int i = 0; i < n && dots.size() < 80; i += step) {
                int base = i * 4;
                if (buf.get(base + 3) < 0.2f) continue;
                pt[0] = buf.get(base);
                pt[1] = buf.get(base + 1);
                pt[2] = buf.get(base + 2);
                float[] clip = Geometry.toClip(vp, pt);
                if (clip[3] >= 0.05f) dots.add(clip);
            }
        } catch (Throwable ignored) {}
        return dots;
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
            boolean camTracked = camera.getTrackingState() == TrackingState.TRACKING;
            TrackingFailureReason failReason = camTracked
                    ? TrackingFailureReason.NONE
                    : camera.getTrackingFailureReason();
            boolean tracked = camTracked;
            for (Anchor a : anchors) tracked &= a.getTrackingState() == TrackingState.TRACKING;

            boolean canAddMore = !angle || anchors.size() < 3;
            long now = SystemClock.uptimeMillis();
            HitPick livePick = (tracked && canAddMore) ? findTarget(frame, camera) : null;
            if (livePick != null) {
                lastHitPose = livePick.pose;
                lastHitPlane = livePick.plane;
                lastHitTier = livePick.tier;
                lastHitTimeMs = now;
            }
            // Hold last valid hit for HIT_HOLD_MS to prevent single-frame flicker dropping taps
            Pose activePose = livePick != null ? livePick.pose
                    : (tracked && canAddMore && lastHitPose != null && now - lastHitTimeMs <= HIT_HOLD_MS ? lastHitPose : null);
            Plane activePlane = livePick != null ? livePick.plane : (activePose != null ? lastHitPlane : null);
            int activeTier = livePick != null ? livePick.tier : (activePose != null ? lastHitTier : TIER_NONE);

            if (pendingAdd && activePose != null && canAddMore) {
                float[] hitPos = activePose.getTranslation();
                boolean distinct = anchors.isEmpty()
                        || Geometry.distance(anchors.get(anchors.size() - 1).getPose().getTranslation(), hitPos) >= 0.005f;
                if (distinct) {
                    try {
                        Plane resolved = resolvePlane(activePlane);
                        Anchor created = (resolved != null && resolved.getTrackingState() == TrackingState.TRACKING)
                                ? resolved.createAnchor(activePose)
                                : session.createAnchor(activePose);
                        anchors.add(created);
                        if (!angle && lockedPlane == null && resolved != null && resolved.getTrackingState() == TrackingState.TRACKING) {
                            lockedPlane = resolved;
                        }
                    } catch (NotTrackingException ignored) {}
                }
            }
            pendingAdd = false;

            ArrayList<float[]> points = new ArrayList<>();
            ArrayList<PlaneOutline> planes = new ArrayList<>();
            ArrayList<float[]> features = new ArrayList<>();
            float[] liveClip = null;
            double liveSegDist = 0;

            if (camTracked) {
                camera.getViewMatrix(view, 0);
                camera.getProjectionMatrix(projection, 0, .05f, 100f);
                Matrix.multiplyMM(vp, 0, projection, 0, view, 0);
                planes = projectPlanes();
                if (planes.isEmpty()) features = projectFeaturePoints(frame);
                if (tracked) {
                    for (Anchor a : anchors) points.add(a.getPose().getTranslation());
                }
                if (activePose != null) {
                    float[] livePos = activePose.getTranslation();
                    liveClip = Geometry.toClip(vp, livePos);
                    if (!points.isEmpty()) {
                        liveSegDist = Geometry.distance(points.get(points.size() - 1), livePos);
                    }
                }
            }

            double value = Geometry.value(mode, points);
            ArrayList<float[]> clips = new ArrayList<>(points.size());
            for (float[] pt : points) clips.add(Geometry.toClip(vp, pt));
            int count = anchors.size();
            boolean ready = activePose != null && (!angle || count<3);
            boolean preview = ready && liveSegDist>=0.005 && !area && !points.isEmpty();
            if(preview) points.add(activePose.getTranslation());
            String[] labels=new String[points.size()];
            if(!angle && !area) for(int i=1;i<points.size();i++)
                labels[i]=BaseScreen.fmt(Geometry.distance(points.get(i-1),points.get(i)),"length");
            if(angle && points.size()==3) labels[2]=BaseScreen.fmt(Geometry.value(mode,points),"angle");
            ArrayList<PlaneOutline> finalPlanes = planes;
            ArrayList<float[]> finalFeatures = features;
            float[] finalLiveClip = liveClip;
            double finalLiveDist = liveSegDist;
            runOnUiThread(() -> show(labels, clips, count, ready, activeTier, value, finalLiveDist,
                    camTracked, failReason, finalPlanes, finalFeatures, finalLiveClip));
        } catch (Throwable e) {
            running = false;
            runOnUiThread(() -> offerFallback("相机或 AR 跟踪中断，请重试或改用照片测量。"));
        }
    }

    private static String trackingHint(TrackingFailureReason reason) {
        if (reason == null) return "请斜持手机缓慢左右平移，扫描桌面";
        switch (reason) {
            case INSUFFICIENT_LIGHT:
                return "光线偏暗，请移到明亮处或打开灯光";
            case EXCESSIVE_MOTION:
                return "移动太快，请放慢手机平移速度";
            case INSUFFICIENT_FEATURES:
                return "表面缺少纹理，保持 30~80 cm 对准书本或桌边平移";
            case CAMERA_UNAVAILABLE:
                return "相机暂时不可用，请检查是否被其他应用占用";
            default:
                return "正在定位空间，请斜持手机缓慢左右平移";
        }
    }

    private static String tierBadge(int tier) {
        switch (tier) {
            case TIER_PLANE_POLY: return "平面已锁定";
            case TIER_PLANE_EXT:  return "平面延展对齐";
            case TIER_DEPTH:      return "深度辅助命中";
            case TIER_POINT:      return "特征点辅助";
            default:              return "";
        }
    }

    private void show(String[] labels, ArrayList<float[]> clips, int n, boolean ready, int tier,
                      double value, double liveDist, boolean camTracked,
                      TrackingFailureReason failReason, ArrayList<PlaneOutline> planes,
                      ArrayList<float[]> features, float[] liveClip) {
        if (isFinishing() || isDestroyed()) return;
        reading = value;
        undo.setEnabled(n > 0);
        add.setEnabled(ready);
        accept.setEnabled(value > 0 && Double.isFinite(value));

        String instruction;
        if (!camTracked) instruction = trackingHint(failReason);
        else if (clips.size() < n) instruction = "请移回已选点附近，或撤销后重选";
        else if (angle && n == 3) instruction = "确认读数或撤销重选";
        else if (!ready) instruction = planes.isEmpty()
                ? "保持 30~80 cm 距离，斜持手机左右平移扫描平面"
                : "移动准星对准高亮平面或物体边缘";
        else if (area) instruction = tierBadge(tier) + " · 沿同一平面依次选点（至少 3 点）";
        else if (angle) instruction = tierBadge(tier) + " · "
                + new String[]{"选取第一条边上的点", "选取角的顶点", "选取另一条边上的点"}[Math.min(n, 2)];
        else instruction = tierBadge(tier) + " · " + (n == 0 ? "选取起点" : "继续加点或完成");

        String label;
        if (accept.isEnabled()) {
            label = (angle || area ? "" : "累计 ") + BaseScreen.fmt(value, mode);
        } else if (n > 0 && liveDist > 0 && !angle) {
            label = "已选 " + n + " 点 · 预览 " + BaseScreen.fmt(liveDist, "length");
        } else {
            label = "已选 " + n + " 点";
        }
        String text = label + "\n" + instruction;
        if (!text.contentEquals(guide.getText())) guide.setText(text);

        overlay.labels=labels; overlay.clips = clips;
        overlay.planes = planes;
        overlay.features = features;
        overlay.liveClip = ready ? liveClip : null;
        overlay.hitTier = ready ? tier : TIER_NONE;
        overlay.invalidate();
    }

    private final class Overlay extends View {
        String[] labels={};
        final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint planeStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint planeFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint previewPen = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path fillPath = new Path();
        final float dp = getResources().getDisplayMetrics().density;
        ArrayList<float[]> clips = new ArrayList<>();
        ArrayList<PlaneOutline> planes = new ArrayList<>();
        ArrayList<float[]> features = new ArrayList<>();
        float[] liveClip;
        int hitTier;

        Overlay() {
            super(ArActivity.this);
            planeStroke.setStyle(Paint.Style.STROKE);
            planeStroke.setStrokeWidth(1.5f * dp);
            planeFill.setStyle(Paint.Style.FILL);
            previewPen.setStyle(Paint.Style.STROKE);
            previewPen.setStrokeWidth(2.5f * dp);
            previewPen.setPathEffect(new DashPathEffect(new float[]{8 * dp, 6 * dp}, 0));
        }

        private void drawClippedLine(Canvas c, float[] p, float[] q, float cx, float cy, Paint paint) {
            float[][] seg = Geometry.clipSegment(p, q, .05f);
            if (seg != null) {
                float[] a = seg[0], b = seg[1];
                c.drawLine(cx * (1 + a[0] / a[3]), cy * (1 - a[1] / a[3]),
                        cx * (1 + b[0] / b[3]), cy * (1 - b[1] / b[3]), paint);
            }
        }

        @Override protected void onDraw(Canvas c) {
            float x = getWidth() / 2f, y = getHeight() / 2f;

            // 1. Detected plane polygons (or sparse feature dots while scanning)
            for (PlaneOutline po : planes) {
                ArrayList<float[]> poly = po.clips;
                int m = poly.size();
                if (m < 3) continue;
                planeFill.setColor(po.locked ? 0x2632faba : 0x16ffffff);
                planeStroke.setColor(po.locked ? 0xaa32faba : 0x66ffffff);
                boolean allInFront = true;
                fillPath.reset();
                for (int i = 0; i < m; i++) {
                    float[] p = poly.get(i);
                    if (p[3] < .05f) {
                        allInFront = false;
                        break;
                    }
                    float px = x * (1 + p[0] / p[3]), py = y * (1 - p[1] / p[3]);
                    if (i == 0) fillPath.moveTo(px, py);
                    else fillPath.lineTo(px, py);
                }
                if (allInFront) {
                    fillPath.close();
                    c.drawPath(fillPath, planeFill);
                }
                for (int i = 0; i < m; i++) {
                    drawClippedLine(c, poly.get(i), poly.get((i + 1) % m), x, y, planeStroke);
                }
            }
            if (planes.isEmpty() && !features.isEmpty()) {
                pen.setStyle(Paint.Style.FILL);
                pen.setColor(0x9932faba);
                for (float[] f : features) {
                    c.drawCircle(x * (1 + f[0] / f[3]), y * (1 - f[1] / f[3]), 2.5f * dp, pen);
                }
            }

            // 2. Live preview segment from last anchor to crosshair
            if (liveClip != null && !clips.isEmpty()) {
                previewPen.setColor(0xccffd461);
                drawClippedLine(c, clips.get(clips.size() - 1), liveClip, x, y, previewPen);
                if (area && clips.size() >= 2) {
                    previewPen.setColor(0x66ffd461);
                    drawClippedLine(c, liveClip, clips.get(0), x, y, previewPen);
                }
            }

            // 3. Placed anchor points & segments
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
                drawClippedLine(c, p, q, x, y, pen);
            }

            pen.setTextSize(15*dp);
            pen.setTextAlign(Paint.Align.CENTER);
            for(int i=1;i<labels.length;i++){
                if(labels[i]==null) continue;
                float[][] segment=Geometry.clipSegment(clips.get(i-1),i<clips.size()?clips.get(i):liveClip,.05f);
                if(segment==null)continue;
                float[] a=segment[0],b=segment[1];
                float w=pen.measureText(labels[i])/2+10*dp;
                float mx=Math.max(w,Math.min(2*x-w,x*(1+(a[0]/a[3]+b[0]/b[3])/2)));
                float my=Math.max(80*dp,Math.min(2*y-92*dp,y*(1-(a[1]/a[3]+b[1]/b[3])/2)));
                pen.setColor(i>=clips.size()?0xffffd454:0xee17181a);
                c.drawRoundRect(mx-w,my-15*dp,mx+w,my+15*dp,15*dp,15*dp,pen);
                pen.setColor(i>=clips.size()?0xff101114:0xffffffff);
                c.drawText(labels[i],mx,my+5*dp,pen);
            }
            // 4. Center crosshair colored by hit tier
            int reticleColor;
            if (hitTier == TIER_PLANE_POLY || hitTier == TIER_PLANE_EXT) reticleColor = 0xff32faba;
            else if (hitTier == TIER_DEPTH) reticleColor = 0xff5ce1ff;
            else if (hitTier == TIER_POINT) reticleColor = 0xffffd461;
            else reticleColor = 0xffffffff;
            pen.setColor(reticleColor);
            c.drawCircle(x, y, 3 * dp, pen);
            pen.setStyle(Paint.Style.STROKE);
            c.drawCircle(x, y, 14 * dp, pen);
        }
    }
}
