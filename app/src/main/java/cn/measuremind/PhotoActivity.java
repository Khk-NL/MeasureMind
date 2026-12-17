package cn.measuremind;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class PhotoActivity extends Activity {
    private final List<float[]> reference = new ArrayList<>(), points = new ArrayList<>();
    private String mode;
    private boolean angle, area;
    private float dp;
    private double scale, value;
    private Photo photo;
    private File shot;
    private TextView guide;
    private Button pick, done, undo;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        mode = getIntent().getStringExtra("mode");
        angle = "angle".equals(mode);
        area = "area".equals(mode);
        dp = getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(0xff151518);
        guide = new TextView(this);
        guide.setGravity(Gravity.CENTER);
        guide.setTextSize(17);
        guide.setTextColor(0xfffafafa);
        guide.setMinLines(2);
        int pad = (int)(14 * dp);
        guide.setPadding(pad, pad, pad, pad);
        root.addView(guide);
        photo = new Photo();
        root.addView(photo, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout row = new LinearLayout(this);
        root.addView(row);
        pick = button(row, "选照片", v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
            try { startActivityForResult(intent, 1); }
            catch (android.content.ActivityNotFoundException e) {
                Toast.makeText(this, "未找到系统文件选择器", Toast.LENGTH_SHORT).show();
            }
        });
        boolean capture=getIntent().getBooleanExtra("capture",false);
        if(capture){
            shot=new File(new File(getCacheDir(),"shots"),state==null?
                java.util.UUID.randomUUID()+".jpg":state.getString("file"));
            button(row,"拍照",v->capturePhoto());
        }
        undo = button(row, "撤销", v -> {
            if (!points.isEmpty()) points.remove(points.size() - 1);
            else if (!reference.isEmpty()) {
                reference.remove(reference.size() - 1);
                scale = 0;
            }
            refresh();
        });
        button(row, "重置", v -> reset());
        done = button(row, "完成", v -> {
            setResult(RESULT_OK, new Intent().putExtra("value", value));
            finish();
        });
        done.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffffd34e));
        done.setTextColor(Color.BLACK);
        setContentView(root);
        reset();
        if(state==null){
            if(capture) capturePhoto();
            else pick.performClick();
        } else if(shot!=null && state.getBoolean("loaded") && shot.length()>0) load(Uri.fromFile(shot));
    }

    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        if(shot!=null){
            state.putString("file",shot.getName());
            state.putBoolean("loaded",photo.image!=null);
        }
    }

    @Override protected void onDestroy(){
        if(isFinishing() && shot!=null) shot.delete();
        super.onDestroy();
    }

    private void capturePhoto(){
        if(!pick.isEnabled())return;
        try {
            shot.getParentFile().mkdirs();
            Uri output=androidx.core.content.FileProvider.getUriForFile(this,"cn.measuremind.capture",shot);
            Intent camera=new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                .putExtra(android.provider.MediaStore.EXTRA_OUTPUT,output)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(camera,2);
        } catch(RuntimeException e){
            guide.setText("无法打开相机，请选照片测量");
        }
    }

    private Button button(LinearLayout row, String text, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(text); button.setTextColor(Color.WHITE); button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff343438));
        button.setPadding(0, 0, 0, 0);
        button.setOnClickListener(listener);
        row.addView(button, new LinearLayout.LayoutParams(0, (int)(56 * dp), 1));
        return button;
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if(result!=RESULT_OK)return;
        if(request==2 && shot!=null)load(Uri.fromFile(shot));
        else if(request==1 && data!=null && data.getData()!=null)load(data.getData());
    }

    private void load(Uri uri){
        pick.setEnabled(false);
        guide.setText("正在读取照片…");
        new Thread(() -> {
            try {
                Bitmap image = decode(uri);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    photo.image = image;
                    pick.setEnabled(true);
                    reset();
                });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> {
                    pick.setEnabled(true);
                    refresh();
                    Toast.makeText(this, "无法读取照片，请重新选择", Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    private Bitmap decode(Uri uri) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, options);
        }
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 2048)
            options.inSampleSize *= 2;
        Bitmap bitmap;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(in, null, options);
        }
        if (bitmap == null) throw new IOException();
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            int orientation = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            Matrix matrix = new Matrix();
            switch (orientation) {
                case 2: matrix.setScale(-1, 1); break;
                case 3: matrix.setRotate(180); break;
                case 4: matrix.setScale(1, -1); break;
                case 5: matrix.setRotate(90); matrix.postScale(-1, 1); break;
                case 6: matrix.setRotate(90); break;
                case 7: matrix.setRotate(-90); matrix.postScale(-1, 1); break;
                case 8: matrix.setRotate(-90); break;
                default: return bitmap;
            }
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        } catch (IOException noExif) {
            return bitmap;
        }
    }

    private void reset() {
        reference.clear();
        points.clear();
        scale = angle ? 1 : 0;
        refresh();
    }

    private void calibrate() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setHint("例如 21");
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("参照物实际长度（厘米）")
                .setView(input).setPositiveButton("确定", null).setNegativeButton("重选", null)
                .setOnDismissListener(d -> {
                    if (scale == 0) reference.remove(1);
                    refresh();
                }).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            double cm;
            try { cm = Double.parseDouble(input.getText().toString().replace(',', '.')); }
            catch (NumberFormatException e) { cm = 0; }
            if (!(cm > 0 && Double.isFinite(cm))) {
                input.setError("请输入大于零的长度");
                return;
            }
            scale = cm / 100 / Geometry.distance(reference.get(0), reference.get(1));
            dialog.dismiss();
        });
    }

    private void refresh() {
        value = Geometry.value(mode, points) * scale * (area ? scale : 1);
        boolean ready = points.size() >= (area || angle ? 3 : 2) && value > 0
                && Double.isFinite(value);
        done.setEnabled(ready);
        done.setAlpha(ready ? 1 : .4f);
        undo.setEnabled(!reference.isEmpty() || !points.isEmpty());
        if (photo.image == null) guide.setText("选择正对测量平面拍摄的照片");
        else if (scale == 0) guide.setText("点选已知长度的两个端点  " + reference.size()
                + "/2\n参照物与待测物须在同一平面，避免斜拍");
        else if (ready) guide.setText(String.format(Locale.CHINA,
                area ? "约 %.2f cm²\n可继续添加顶点" : angle ? "约 %.1f°" : "累计 %.2f cm · 可继续加点",
                value * (area ? 10000 : angle ? 1 : 100)));
        else if (angle) guide.setText("平面角度 · 依次点击边上的点、角顶点、另一边上的点\n已选 " + points.size() + "/3");
        else if (area) guide.setText("沿轮廓依次点击至少三个顶点，避免交叉\n已选 " + points.size() + " 点，自动闭合");
        else guide.setText("点击待测线段的两个端点  " + points.size() + "/2");
        photo.invalidate();
    }

    private final class Photo extends View {
        Bitmap image;
        final RectF frame = new RectF();
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float zoom;

        Photo() {
            super(PhotoActivity.this);
            setBackgroundColor(0xff09090b);
            paint.setStrokeWidth(3 * dp);
            paint.setTextSize(15 * dp);
            paint.setFakeBoldText(true);
            paint.setShadowLayer(3 * dp, 0, dp, Color.BLACK);
        }

        @Override protected void onDraw(Canvas canvas) {
            if (image == null) return;
            zoom = Math.min((float)getWidth() / image.getWidth(), (float)getHeight() / image.getHeight());
            float x = (getWidth() - image.getWidth() * zoom) / 2;
            float y = (getHeight() - image.getHeight() * zoom) / 2;
            frame.set(x, y, getWidth() - x, getHeight() - y);
            canvas.drawBitmap(image, null, frame, null);
            canvas.translate(x, y);
            drawPoints(canvas, reference, 0xffffca53, "参");
            drawPoints(canvas, points, 0xff27f5d4, "");
        }

        private void drawPoints(Canvas canvas, List<float[]> list, int color, String prefix) {
            int n = list.size();
            for (int i = 0; i < n; i++) {
                float[] p = list.get(i);
                float x = p[0] * zoom, y = p[1] * zoom;
                paint.setColor(color);
                if (i > 0 || (area && n >= 3)) {
                    float[] prev = list.get(i == 0 ? n - 1 : i - 1);
                    canvas.drawLine(x, y, prev[0] * zoom, prev[1] * zoom, paint);
                }
                canvas.drawCircle(x, y, dp * 5, paint);
                paint.setColor(Color.WHITE);
                canvas.drawText(prefix + (i + 1), x + dp * 7, y - dp * 7, paint);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (image == null || !pick.isEnabled()) return false;
            if (e.getAction() != MotionEvent.ACTION_UP || !frame.contains(e.getX(), e.getY())) return true;
            if (angle && points.size() >= 3) return true;
            List<float[]> list = scale == 0 ? reference : points;
            float[] p = {(e.getX() - frame.left) / zoom, (e.getY() - frame.top) / zoom, 0};
            for (float[] previous : list)
                if (Geometry.distance(previous, p) * zoom < 3 * dp) return true;
            list.add(p);
            refresh();
            if (scale == 0 && reference.size() == 2) calibrate();
            return true;
        }
    }
}
