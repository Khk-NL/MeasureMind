/*
 * Camera background renderer. Adapted from the approach in Google's ARCore
 * Android SDK samples (google-ar/arcore-android-sdk, Apache License 2.0).
 */
package cn.measuremind;
// Adapted from Pixel Measure. See LICENSE-PixelMeasure.txt (MIT).

import android.opengl.GLES11Ext;
import android.opengl.GLES20;

import com.google.ar.core.Coordinates2d;
import com.google.ar.core.Frame;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

final class BackgroundRenderer {
    private static final String VS =
            "attribute vec4 a_Position;\n" +
            "attribute vec2 a_TexCoord;\n" +
            "varying vec2 v_TexCoord;\n" +
            "void main() { gl_Position = a_Position; v_TexCoord = a_TexCoord; }\n";
    private static final String FS =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "varying vec2 v_TexCoord;\n" +
            "uniform samplerExternalOES u_Texture;\n" +
            "void main() { gl_FragColor = texture2D(u_Texture, v_TexCoord); }\n";

    private static final float[] QUAD_NDC = {-1f, -1f, +1f, -1f, -1f, +1f, +1f, +1f};

    private static final String LOUPE_VS =
            "attribute vec4 a_Position;\n" +
            "attribute vec2 a_TexCoord;\n" +
            "attribute vec2 a_Local;\n" +
            "varying vec2 v_TexCoord;\n" +
            "varying vec2 v_Local;\n" +
            "void main() { gl_Position = a_Position; v_TexCoord = a_TexCoord; v_Local = a_Local; }\n";
    private static final String LOUPE_FS =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "varying vec2 v_TexCoord;\n" +
            "varying vec2 v_Local;\n" +
            "uniform samplerExternalOES u_Texture;\n" +
            "void main() {\n" +
            "  float d = dot(v_Local, v_Local);\n" +
            "  if (d > 1.0) discard;\n" +
            "  gl_FragColor = texture2D(u_Texture, v_TexCoord);\n" +
            "}\n";
    private static final float[] LOCAL = {-1f, -1f, +1f, -1f, -1f, +1f, +1f, +1f};

    private final FloatBuffer loupeSrc = direct(8), loupeTex = direct(8), loupeDst = direct(8), loupeLocal = direct(8);
    private int loupeProgram, lPosition, lTexCoord, lLocal, lTexture;

    private static FloatBuffer direct(int n) {
        return ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    private final FloatBuffer quadCoords;
    private final FloatBuffer quadTexCoords;
    private int textureId = -1;
    private int program;
    private int aPosition;
    private int aTexCoord;
    private int uTexture;
    private boolean texCoordsInitialized;

    BackgroundRenderer() {
        quadCoords = ByteBuffer.allocateDirect(QUAD_NDC.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quadCoords.put(QUAD_NDC).position(0);
        quadTexCoords = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    int getTextureId() { return textureId; }

    void createOnGlThread() {
        texCoordsInitialized = false;
        int[] tex = new int[1];
        GLES20.glGenTextures(1, tex, 0);
        textureId = tex[0];
        int target = GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
        GLES20.glBindTexture(target, textureId);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);

        program = linkProgram(VS, FS);
        aPosition = GLES20.glGetAttribLocation(program, "a_Position");
        aTexCoord = GLES20.glGetAttribLocation(program, "a_TexCoord");
        uTexture = GLES20.glGetUniformLocation(program, "u_Texture");

        loupeProgram = linkProgram(LOUPE_VS, LOUPE_FS);
        lPosition = GLES20.glGetAttribLocation(loupeProgram, "a_Position");
        lTexCoord = GLES20.glGetAttribLocation(loupeProgram, "a_TexCoord");
        lLocal = GLES20.glGetAttribLocation(loupeProgram, "a_Local");
        lTexture = GLES20.glGetUniformLocation(loupeProgram, "u_Texture");
        loupeLocal.position(0);
        loupeLocal.put(LOCAL).position(0);
    }

    /**
     * Draws a round magnifier of the camera image: the area around pixel (srcX, srcY) at
     * {@code zoom}x, shown in a circle of radius r centred on (dstX, dstY). The source square
     * is mapped to camera texture coordinates with ARCore's own display transform, so the
     * loupe shows exactly what is under the point.
     */
    void drawLoupe(Frame frame, int w, int h, float srcX, float srcY, float dstX, float dstY, float r, float zoom) {
        if (loupeProgram == 0 || textureId < 0 || frame.getTimestamp() == 0 || w == 0 || h == 0) return;
        float sx = srcX / w * 2f - 1f, sy = 1f - srcY / h * 2f;
        float hx = (r / zoom) / w * 2f, hy = (r / zoom) / h * 2f;
        loupeSrc.position(0);
        loupeSrc.put(new float[] {sx - hx, sy - hy, sx + hx, sy - hy, sx - hx, sy + hy, sx + hx, sy + hy}).position(0);
        loupeTex.position(0);
        frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, loupeSrc,
                Coordinates2d.TEXTURE_NORMALIZED, loupeTex);
        float dx = dstX / w * 2f - 1f, dy = 1f - dstY / h * 2f;
        float rx = r / w * 2f, ry = r / h * 2f;
        loupeDst.position(0);
        loupeDst.put(new float[] {dx - rx, dy - ry, dx + rx, dy - ry, dx - rx, dy + ry, dx + rx, dy + ry}).position(0);
        loupeTex.position(0);
        loupeLocal.position(0);

        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
        GLES20.glUseProgram(loupeProgram);
        GLES20.glUniform1i(lTexture, 0);
        GLES20.glVertexAttribPointer(lPosition, 2, GLES20.GL_FLOAT, false, 0, loupeDst);
        GLES20.glVertexAttribPointer(lTexCoord, 2, GLES20.GL_FLOAT, false, 0, loupeTex);
        GLES20.glVertexAttribPointer(lLocal, 2, GLES20.GL_FLOAT, false, 0, loupeLocal);
        GLES20.glEnableVertexAttribArray(lPosition);
        GLES20.glEnableVertexAttribArray(lTexCoord);
        GLES20.glEnableVertexAttribArray(lLocal);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(lPosition);
        GLES20.glDisableVertexAttribArray(lTexCoord);
        GLES20.glDisableVertexAttribArray(lLocal);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
    }

    /** Reads the current framebuffer (camera image only) into an upright ARGB bitmap. GL thread. */
    static android.graphics.Bitmap capture(int w, int h) {
        ByteBuffer buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf);
        android.graphics.Bitmap raw = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        buf.position(0);
        raw.copyPixelsFromBuffer(buf);   // RGBA bytes match ARGB_8888's in-memory order
        android.graphics.Matrix flip = new android.graphics.Matrix();
        flip.preScale(1f, -1f);
        android.graphics.Bitmap upright = android.graphics.Bitmap.createBitmap(raw, 0, 0, w, h, flip, false);
        raw.recycle();
        return upright;
    }

    void draw(Frame frame) {
        if (program == 0 || textureId < 0) return;
        if (!texCoordsInitialized || frame.hasDisplayGeometryChanged()) {
            quadCoords.position(0);
            quadTexCoords.position(0);
            frame.transformCoordinates2d(
                    Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, quadCoords,
                    Coordinates2d.TEXTURE_NORMALIZED, quadTexCoords);
            texCoordsInitialized = true;
        }
        if (frame.getTimestamp() == 0) return; // camera has not produced a frame yet

        quadCoords.position(0);
        quadTexCoords.position(0);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthMask(false);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
        GLES20.glUseProgram(program);
        GLES20.glUniform1i(uTexture, 0);
        GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, quadCoords);
        GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 0, quadTexCoords);
        GLES20.glEnableVertexAttribArray(aPosition);
        GLES20.glEnableVertexAttribArray(aTexCoord);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(aPosition);
        GLES20.glDisableVertexAttribArray(aTexCoord);
        GLES20.glDepthMask(true);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
    }

    private static int linkProgram(String vsSrc, String fsSrc) {
        int vs = compile(GLES20.GL_VERTEX_SHADER, vsSrc);
        int fs = compile(GLES20.GL_FRAGMENT_SHADER, fsSrc);
        int prog = GLES20.glCreateProgram();
        GLES20.glAttachShader(prog, vs);
        GLES20.glAttachShader(prog, fs);
        GLES20.glLinkProgram(prog);
        GLES20.glDeleteShader(vs);
        GLES20.glDeleteShader(fs);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES20.glGetProgramInfoLog(prog);
            GLES20.glDeleteProgram(prog);
            throw new IllegalStateException("Program link failed: " + log);
        }
        return prog;
    }

    private static int compile(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES20.glGetShaderInfoLog(s);
            GLES20.glDeleteShader(s);
            throw new IllegalStateException("Shader compile failed: " + log);
        }
        return s;
    }
}
