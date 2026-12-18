package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseArray;

import com.google.android.gms.vision.Frame;
import com.google.android.gms.vision.face.Face;
import com.google.android.gms.vision.face.FaceDetector;

import org.webrtc.GlRectDrawer;
import org.webrtc.GlTextureFrameBuffer;
import org.webrtc.TextureBufferImpl;
import org.webrtc.VideoFrame;
import org.webrtc.VideoFrameDrawer;
import org.webrtc.YuvConverter;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Real-time GPU face blur for round video notes, in-app camera recording, and VoIP video calls.
 */
public class DrgFaceBlur {
  private static final int MAX_FACES = 4;
  private static final int DETECT_MAX_DIM = 160;
  private static final long DETECT_INTERVAL_MS = 65L;
  private static final long FACE_HOLD_MS = 450L;

  private static volatile byte enabledCache = 0; // 0=unset, 1=false, 2=true
  private static volatile SharedPreferences gspCache = null;

  private static SharedPreferences gsp() {
    SharedPreferences p = gspCache;
    if (p != null) return p;
    Context c = ApplicationLoader.applicationContext;
    if (c == null) return null;
    p = c.getSharedPreferences("drg_global", 0);
    gspCache = p;
    return p;
  }

  public static boolean isEnabled() {
    byte c = enabledCache;
    if (c != 0) return c == 2;
    try {
      SharedPreferences p = gsp();
      if (p == null) return false;
      boolean v = p.getBoolean("face_blur", false);
      enabledCache = (byte) (v ? 2 : 1);
      return v;
    } catch (Throwable ignored) {
      return false;
    }
  }

  public static void setEnabled(boolean on) {
    enabledCache = (byte) (on ? 2 : 1);
    try {
      SharedPreferences p = gsp();
      if (p != null) {
        p.edit().putBoolean("face_blur", on).apply();
      }
    } catch (Throwable ignored) {}
    if (!on) {
      DetectorEngine.clearFaces();
    }
  }

  private static final class FaceBox {
    float cx, glCy, rx, ry;
    FaceBox(float cx, float glCy, float rx, float ry) {
      this.cx = cx;
      this.glCy = glCy;
      this.rx = rx;
      this.ry = ry;
    }
  }

  private static final class DetectorEngine {
    private static HandlerThread thread;
    private static Handler handler;
    private static volatile boolean busy = false;
    private static volatile long lastSubmitMs = 0L;
    private static volatile long lastValidMs = 0L;
    private static final Object LOCK = new Object();
    private static final float[] smoothedFaces = new float[MAX_FACES * 4];
    private static volatile int smoothedCount = 0;

    private static FaceDetector gmsDetector;
    private static boolean gmsInitTried = false;
    private static android.media.FaceDetector androidDetector;
    private static int androidDetW = 0, androidDetH = 0;
    private static Bitmap argbBitmap;
    private static Bitmap rgb565Bitmap;

    private static synchronized void ensureThread() {
      if (handler != null) return;
      thread = new HandlerThread("DrgFaceBlurDetector");
      thread.start();
      handler = new Handler(thread.getLooper());
    }

    static void clearFaces() {
      synchronized (LOCK) {
        smoothedCount = 0;
        lastValidMs = 0L;
      }
    }

    static boolean shouldSampleNow() {
      if (busy) return false;
      long now = SystemClock.uptimeMillis();
      return now - lastSubmitMs >= DETECT_INTERVAL_MS;
    }

    static int copyFaces(float[] out4x4) {
      long now = SystemClock.uptimeMillis();
      synchronized (LOCK) {
        if (smoothedCount <= 0 || now - lastValidMs > FACE_HOLD_MS) {
          smoothedCount = 0;
          return 0;
        }
        int cnt = Math.min(MAX_FACES, smoothedCount);
        System.arraycopy(smoothedFaces, 0, out4x4, 0, cnt * 4);
        return cnt;
      }
    }

    static void submitFrame(final byte[] rgbaCopy, final int w, final int h) {
      if (rgbaCopy == null || w <= 0 || h <= 0 || busy) return;
      busy = true;
      lastSubmitMs = SystemClock.uptimeMillis();
      ensureThread();
      handler.post(() -> {
        try {
          detectInternal(rgbaCopy, w, h);
        } catch (Throwable ignored) {
        } finally {
          busy = false;
        }
      });
    }

    private static void detectInternal(byte[] rgba, int w, int h) {
      if (argbBitmap == null || argbBitmap.getWidth() != w || argbBitmap.getHeight() != h) {
        if (argbBitmap != null) argbBitmap.recycle();
        argbBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
      }
      argbBitmap.copyPixelsFromBuffer(ByteBuffer.wrap(rgba));

      List<FaceBox> detected = new ArrayList<>(MAX_FACES);
      boolean usedGms = false;

      Context ctx = ApplicationLoader.applicationContext;
      if (ctx != null) {
        if (!gmsInitTried) {
          gmsInitTried = true;
          try {
            gmsDetector = new FaceDetector.Builder(ctx)
                .setTrackingEnabled(true)
                .setMode(FaceDetector.FAST_MODE)
                .setLandmarkType(FaceDetector.NO_LANDMARKS)
                .setClassificationType(FaceDetector.NO_CLASSIFICATIONS)
                .setProminentFaceOnly(false)
                .setMinFaceSize(0.08f)
                .build();
          } catch (Throwable ignored) {
            gmsDetector = null;
          }
        }
        if (gmsDetector != null && gmsDetector.isOperational()) {
          usedGms = true;
          Frame frame = new Frame.Builder().setBitmap(argbBitmap).build();
          SparseArray<Face> faces = gmsDetector.detect(frame);
          if (faces != null) {
            for (int i = 0; i < faces.size() && detected.size() < MAX_FACES; i++) {
              Face f = faces.valueAt(i);
              if (f == null || f.getWidth() <= 0 || f.getHeight() <= 0) continue;
              float cx = clamp01((f.getPosition().x + f.getWidth() * 0.5f) / w);
              float cy = clamp01((f.getPosition().y + f.getHeight() * 0.5f) / h);
              float rx = clamp((f.getWidth() * 0.62f) / w, 0.045f, 0.65f);
              float ry = clamp((f.getHeight() * 0.72f) / h, 0.055f, 0.75f);
              detected.add(new FaceBox(cx, 1.0f - cy, rx, ry));
            }
          }
        }
      }

      if (!usedGms) {
        if (rgb565Bitmap == null || rgb565Bitmap.getWidth() != w || rgb565Bitmap.getHeight() != h) {
          if (rgb565Bitmap != null) rgb565Bitmap.recycle();
          rgb565Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        }
        android.graphics.Canvas cv = new android.graphics.Canvas(rgb565Bitmap);
        cv.drawBitmap(argbBitmap, 0f, 0f, null);
        if (androidDetector == null || androidDetW != w || androidDetH != h) {
          androidDetector = new android.media.FaceDetector(w, h, MAX_FACES);
          androidDetW = w;
          androidDetH = h;
        }
        android.media.FaceDetector.Face[] faces = new android.media.FaceDetector.Face[MAX_FACES];
        int count = androidDetector.findFaces(rgb565Bitmap, faces);
        android.graphics.PointF mid = new android.graphics.PointF();
        for (int i = 0; i < count; i++) {
          android.media.FaceDetector.Face f = faces[i];
          if (f == null || f.confidence() < 0.3f) continue;
          f.getMidPoint(mid);
          float ed = Math.max(4f, f.eyesDistance());
          float cx = clamp01(mid.x / w);
          float cy = clamp01((mid.y + ed * 0.25f) / h);
          float rx = clamp((ed * 1.15f) / w, 0.045f, 0.65f);
          float ry = clamp((ed * 1.45f) / h, 0.055f, 0.75f);
          detected.add(new FaceBox(cx, 1.0f - cy, rx, ry));
        }
      }

      if (!detected.isEmpty()) {
        long now = SystemClock.uptimeMillis();
        synchronized (LOCK) {
          int prevCount = (now - lastValidMs <= FACE_HOLD_MS) ? smoothedCount : 0;
          float[] next = new float[MAX_FACES * 4];
          for (int i = 0; i < detected.size(); i++) {
            FaceBox fb = detected.get(i);
            int bestIdx = -1;
            float bestDist = 0.22f * 0.22f;
            for (int p = 0; p < prevCount; p++) {
              float dx = smoothedFaces[p * 4] - fb.cx;
              float dy = smoothedFaces[p * 4 + 1] - fb.glCy;
              float d2 = dx * dx + dy * dy;
              if (d2 < bestDist) {
                bestDist = d2;
                bestIdx = p;
              }
            }
            if (bestIdx >= 0) {
              float k = 0.45f;
              next[i * 4] = lerp(smoothedFaces[bestIdx * 4], fb.cx, k);
              next[i * 4 + 1] = lerp(smoothedFaces[bestIdx * 4 + 1], fb.glCy, k);
              next[i * 4 + 2] = lerp(smoothedFaces[bestIdx * 4 + 2], fb.rx, k);
              next[i * 4 + 3] = lerp(smoothedFaces[bestIdx * 4 + 3], fb.ry, k);
            } else {
              next[i * 4] = fb.cx;
              next[i * 4 + 1] = fb.glCy;
              next[i * 4 + 2] = fb.rx;
              next[i * 4 + 3] = fb.ry;
            }
          }
          System.arraycopy(next, 0, smoothedFaces, 0, detected.size() * 4);
          smoothedCount = detected.size();
          lastValidMs = now;
        }
      }
    }

    private static float clamp01(float v) {
      return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float clamp(float v, float lo, float hi) {
      return v < lo ? lo : (v > hi ? hi : v);
    }

    private static float lerp(float a, float b, float t) {
      return a + (b - a) * t;
    }
  }

  private static final String VERT_SHADER =
      "attribute vec4 aPos;\n" +
      "attribute vec2 aTex;\n" +
      "varying vec2 vTexCoord;\n" +
      "void main() {\n" +
      "  gl_Position = aPos;\n" +
      "  vTexCoord = aTex;\n" +
      "}\n";

  private static final String FLIP_FRAG_SHADER =
      "precision mediump float;\n" +
      "varying vec2 vTexCoord;\n" +
      "uniform sampler2D sTexture;\n" +
      "void main() {\n" +
      "  gl_FragColor = texture2D(sTexture, vec2(vTexCoord.x, 1.0 - vTexCoord.y));\n" +
      "}\n";

  private static final String BLUR_FRAG_SHADER =
      "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" +
      "precision highp float;\n" +
      "#else\n" +
      "precision mediump float;\n" +
      "#endif\n" +
      "varying vec2 vTexCoord;\n" +
      "uniform sampler2D sTexture;\n" +
      "uniform int uFaceCount;\n" +
      "uniform vec4 uFaces[4];\n" +
      "uniform vec2 uTexelSize;\n" +
      "void main() {\n" +
      "  vec4 base = texture2D(sTexture, vTexCoord);\n" +
      "  float mask = 0.0;\n" +
      "  vec2 blurRadius = vec2(0.0);\n" +
      "  for (int i = 0; i < 4; i++) {\n" +
      "    if (i >= uFaceCount) break;\n" +
      "    vec4 f = uFaces[i];\n" +
      "    vec2 d = (vTexCoord - f.xy) / max(f.zw, vec2(0.02));\n" +
      "    float dist = dot(d, d);\n" +
      "    float m = 1.0 - smoothstep(0.55, 1.08, dist);\n" +
      "    if (m > mask) {\n" +
      "      mask = m;\n" +
      "      blurRadius = f.zw * 0.28;\n" +
      "    }\n" +
      "  }\n" +
      "  if (mask <= 0.004) {\n" +
      "    gl_FragColor = base;\n" +
      "    return;\n" +
      "  }\n" +
      "  vec2 r1 = max(blurRadius * 0.45, uTexelSize * 4.0);\n" +
      "  vec2 r2 = max(blurRadius * 0.95, uTexelSize * 9.0);\n" +
      "  vec2 qStep = max(blurRadius * 0.22, uTexelSize * 3.0);\n" +
      "  vec2 qUv = floor(vTexCoord / qStep + 0.5) * qStep;\n" +
      "  vec2 cUv = mix(vTexCoord, qUv, 0.55);\n" +
      "  vec4 acc = texture2D(sTexture, clamp(cUv, 0.001, 0.999)) * 2.0;\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2( r1.x,  0.0 ), 0.001, 0.999));\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2(-r1.x,  0.0 ), 0.001, 0.999));\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2( 0.0 ,  r1.y), 0.001, 0.999));\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2( 0.0 , -r1.y), 0.001, 0.999));\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2( r1.x * 0.707,  r1.y * 0.707), 0.001, 0.999));\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2(-r1.x * 0.707,  r1.y * 0.707), 0.001, 0.999));\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2( r1.x * 0.707, -r1.y * 0.707), 0.001, 0.999));\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2(-r1.x * 0.707, -r1.y * 0.707), 0.001, 0.999));\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2( r2.x,  0.0 ), 0.001, 0.999)) * 0.75;\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2(-r2.x,  0.0 ), 0.001, 0.999)) * 0.75;\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2( 0.0 ,  r2.y), 0.001, 0.999)) * 0.75;\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2( 0.0 , -r2.y), 0.001, 0.999)) * 0.75;\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2( r2.x * 0.707,  r2.y * 0.707), 0.001, 0.999)) * 0.75;\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2(-r2.x * 0.707,  r2.y * 0.707), 0.001, 0.999)) * 0.75;\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2( r2.x * 0.707, -r2.y * 0.707), 0.001, 0.999)) * 0.75;\n" +
      "  acc += texture2D(sTexture, clamp(cUv + vec2(-r2.x * 0.707, -r2.y * 0.707), 0.001, 0.999)) * 0.75;\n" +
      "  vec4 blurred = acc / 16.0;\n" +
      "  gl_FragColor = mix(base, blurred, mask);\n" +
      "}\n";

  private static int compileShader(int type, String src) {
    int sh = GLES20.glCreateShader(type);
    if (sh == 0) return 0;
    GLES20.glShaderSource(sh, src);
    GLES20.glCompileShader(sh);
    int[] st = new int[1];
    GLES20.glGetShaderiv(sh, GLES20.GL_COMPILE_STATUS, st, 0);
    if (st[0] == 0) {
      GLES20.glDeleteShader(sh);
      return 0;
    }
    return sh;
  }

  private static int createProgram(String frag) {
    int vs = compileShader(GLES20.GL_VERTEX_SHADER, VERT_SHADER);
    int fs = compileShader(GLES20.GL_FRAGMENT_SHADER, frag);
    if (vs == 0 || fs == 0) {
      if (vs != 0) GLES20.glDeleteShader(vs);
      if (fs != 0) GLES20.glDeleteShader(fs);
      return 0;
    }
    int prog = GLES20.glCreateProgram();
    GLES20.glAttachShader(prog, vs);
    GLES20.glAttachShader(prog, fs);
    GLES20.glLinkProgram(prog);
    int[] st = new int[1];
    GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, st, 0);
    GLES20.glDeleteShader(vs);
    GLES20.glDeleteShader(fs);
    if (st[0] == 0) {
      GLES20.glDeleteProgram(prog);
      return 0;
    }
    return prog;
  }

  /**
   * Per-EGL-context OpenGL blur helper. Thread-bound to its GL context.
   */
  public static final class GlBlurSession {
    private static final float[] QUAD_POS = {-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f};
    private static final float[] QUAD_TEX = {0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f};

    private FloatBuffer posBuf;
    private FloatBuffer texBuf;
    private int flipProg = 0, flipPosLoc = -1, flipTexLoc = -1, flipSamplerLoc = -1;
    private int blurProg = 0, blurPosLoc = -1, blurTexLoc = -1, blurSamplerLoc = -1;
    private int blurCountLoc = -1, blurFacesLoc = -1, blurTexelLoc = -1;

    private int offTex = 0, offFbo = 0, offW = 0, offH = 0;
    private int detTex = 0, detFbo = 0, detW = 0, detH = 0;
    private ByteBuffer readBuf;
    private byte[] rgbaCopy;
    private final float[] faceArr = new float[MAX_FACES * 4];
    private final int[] tmpAttrib = new int[2];
    private boolean captureActive = false;

    private int saveAndEnableAttrib(int loc) {
      if (loc < 0) return 0;
      GLES20.glGetVertexAttribiv(loc, GLES20.GL_VERTEX_ATTRIB_ARRAY_ENABLED, tmpAttrib, 0);
      int prev = tmpAttrib[0];
      if (prev == 0) GLES20.glEnableVertexAttribArray(loc);
      return prev;
    }

    private static void restoreAttrib(int loc, int prevEnabled) {
      if (loc >= 0 && prevEnabled == 0) {
        GLES20.glDisableVertexAttribArray(loc);
      }
    }

    public boolean isCaptureActive() {
      return captureActive;
    }

    public int getFboId() {
      return captureActive ? offFbo : 0;
    }

    private boolean ensurePrograms() {
      if (posBuf == null) {
        posBuf = ByteBuffer.allocateDirect(QUAD_POS.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        posBuf.put(QUAD_POS).position(0);
        texBuf = ByteBuffer.allocateDirect(QUAD_TEX.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        texBuf.put(QUAD_TEX).position(0);
      }
      if (flipProg == 0) {
        flipProg = createProgram(FLIP_FRAG_SHADER);
        if (flipProg == 0) return false;
        flipPosLoc = GLES20.glGetAttribLocation(flipProg, "aPos");
        flipTexLoc = GLES20.glGetAttribLocation(flipProg, "aTex");
        flipSamplerLoc = GLES20.glGetUniformLocation(flipProg, "sTexture");
      }
      if (blurProg == 0) {
        blurProg = createProgram(BLUR_FRAG_SHADER);
        if (blurProg == 0) return false;
        blurPosLoc = GLES20.glGetAttribLocation(blurProg, "aPos");
        blurTexLoc = GLES20.glGetAttribLocation(blurProg, "aTex");
        blurSamplerLoc = GLES20.glGetUniformLocation(blurProg, "sTexture");
        blurCountLoc = GLES20.glGetUniformLocation(blurProg, "uFaceCount");
        blurFacesLoc = GLES20.glGetUniformLocation(blurProg, "uFaces");
        blurTexelLoc = GLES20.glGetUniformLocation(blurProg, "uTexelSize");
      }
      return true;
    }

    private boolean ensureOffscreen(int w, int h) {
      if (w <= 0 || h <= 0) return false;
      if (offFbo != 0 && offW == w && offH == h) return true;
      if (offTex == 0) {
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        offTex = t[0];
      }
      if (offFbo == 0) {
        int[] f = new int[1];
        GLES20.glGenFramebuffers(1, f, 0);
        offFbo = f[0];
      }
      GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, offTex);
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
      GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
      GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, offFbo);
      GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, offTex, 0);
      int st = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER);
      GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
      GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
      if (st != GLES20.GL_FRAMEBUFFER_COMPLETE) return false;
      offW = w;
      offH = h;
      return true;
    }

    private boolean ensureDetectBuffer(int srcW, int srcH) {
      int dw, dh;
      if (srcW >= srcH) {
        dw = Math.min(DETECT_MAX_DIM, srcW);
        dh = Math.max(16, Math.round(dw * (srcH / (float) srcW)));
      } else {
        dh = Math.min(DETECT_MAX_DIM, srcH);
        dw = Math.max(16, Math.round(dh * (srcW / (float) srcH)));
      }
      if (detFbo != 0 && detW == dw && detH == dh) return true;
      if (detTex == 0) {
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        detTex = t[0];
      }
      if (detFbo == 0) {
        int[] f = new int[1];
        GLES20.glGenFramebuffers(1, f, 0);
        detFbo = f[0];
      }
      GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, detTex);
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
      GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, dw, dh, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
      GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, detFbo);
      GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, detTex, 0);
      int st = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER);
      GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
      GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
      if (st != GLES20.GL_FRAMEBUFFER_COMPLETE) return false;
      detW = dw;
      detH = dh;
      readBuf = ByteBuffer.allocateDirect(dw * dh * 4).order(ByteOrder.nativeOrder());
      rgbaCopy = new byte[dw * dh * 4];
      return true;
    }

    public boolean beginFrame(int w, int h) {
      captureActive = false;
      if (!isEnabled() || w <= 0 || h <= 0) return false;
      if (!ensurePrograms() || !ensureOffscreen(w, h)) return false;
      GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, offFbo);
      GLES20.glViewport(0, 0, w, h);
      GLES20.glClearColor(0f, 0f, 0f, 1f);
      GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
      captureActive = true;
      return true;
    }

    public void endFrameAndDrawToFbo(int targetFbo, int w, int h) {
      if (!captureActive) return;
      captureActive = false;

      boolean blendWas = GLES20.glIsEnabled(GLES20.GL_BLEND);
      boolean scissorWas = GLES20.glIsEnabled(GLES20.GL_SCISSOR_TEST);
      boolean depthWas = GLES20.glIsEnabled(GLES20.GL_DEPTH_TEST);
      if (blendWas) GLES20.glDisable(GLES20.GL_BLEND);
      if (scissorWas) GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
      if (depthWas) GLES20.glDisable(GLES20.GL_DEPTH_TEST);

      if (DetectorEngine.shouldSampleNow() && ensureDetectBuffer(w, h)) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, detFbo);
        GLES20.glViewport(0, 0, detW, detH);
        GLES20.glUseProgram(flipProg);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, offTex);
        GLES20.glUniform1i(flipSamplerLoc, 0);
        posBuf.position(0);
        texBuf.position(0);
        int prevFlipPos = saveAndEnableAttrib(flipPosLoc);
        int prevFlipTex = saveAndEnableAttrib(flipTexLoc);
        GLES20.glVertexAttribPointer(flipPosLoc, 2, GLES20.GL_FLOAT, false, 0, posBuf);
        GLES20.glVertexAttribPointer(flipTexLoc, 2, GLES20.GL_FLOAT, false, 0, texBuf);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        restoreAttrib(flipPosLoc, prevFlipPos);
        restoreAttrib(flipTexLoc, prevFlipTex);

        readBuf.position(0);
        GLES20.glPixelStorei(GLES20.GL_PACK_ALIGNMENT, 4);
        GLES20.glReadPixels(0, 0, detW, detH, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, readBuf);
        readBuf.position(0);
        readBuf.get(rgbaCopy);
        DetectorEngine.submitFrame(rgbaCopy, detW, detH);
      }

      int faceCount = DetectorEngine.copyFaces(faceArr);
      GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targetFbo);
      GLES20.glViewport(0, 0, w, h);
      GLES20.glUseProgram(blurProg);
      GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
      GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, offTex);
      GLES20.glUniform1i(blurSamplerLoc, 0);
      GLES20.glUniform1i(blurCountLoc, faceCount);
      if (faceCount > 0) {
        GLES20.glUniform4fv(blurFacesLoc, MAX_FACES, faceArr, 0);
      }
      GLES20.glUniform2f(blurTexelLoc, 1f / Math.max(1, w), 1f / Math.max(1, h));
      posBuf.position(0);
      texBuf.position(0);
      int prevBlurPos = saveAndEnableAttrib(blurPosLoc);
      int prevBlurTex = saveAndEnableAttrib(blurTexLoc);
      GLES20.glVertexAttribPointer(blurPosLoc, 2, GLES20.GL_FLOAT, false, 0, posBuf);
      GLES20.glVertexAttribPointer(blurTexLoc, 2, GLES20.GL_FLOAT, false, 0, texBuf);
      GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
      restoreAttrib(blurPosLoc, prevBlurPos);
      restoreAttrib(blurTexLoc, prevBlurTex);
      GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
      GLES20.glUseProgram(0);

      if (depthWas) GLES20.glEnable(GLES20.GL_DEPTH_TEST);
      if (scissorWas) GLES20.glEnable(GLES20.GL_SCISSOR_TEST);
      if (blendWas) GLES20.glEnable(GLES20.GL_BLEND);
    }

    public void release() {
      captureActive = false;
      if (flipProg != 0) { GLES20.glDeleteProgram(flipProg); flipProg = 0; }
      if (blurProg != 0) { GLES20.glDeleteProgram(blurProg); blurProg = 0; }
      if (offTex != 0) { GLES20.glDeleteTextures(1, new int[]{offTex}, 0); offTex = 0; }
      if (offFbo != 0) { GLES20.glDeleteFramebuffers(1, new int[]{offFbo}, 0); offFbo = 0; }
      if (detTex != 0) { GLES20.glDeleteTextures(1, new int[]{detTex}, 0); detTex = 0; }
      if (detFbo != 0) { GLES20.glDeleteFramebuffers(1, new int[]{detFbo}, 0); detFbo = 0; }
      offW = offH = detW = detH = 0;
    }
  }

  /**
   * WebRTC CapturerObserver GL frame blur helper for video calls.
   */
  public static final class WebRtcBlur {
    private static final class OutSlot {
      final GlTextureFrameBuffer fbo = new GlTextureFrameBuffer(GLES20.GL_RGBA);
      volatile boolean inUse = false;
    }

    private GlRectDrawer glDrawer;
    private VideoFrameDrawer frameDrawer;
    private YuvConverter yuvConverter;
    private GlBlurSession blurSession;
    private Handler glHandler;
    private final OutSlot[] pool = new OutSlot[]{new OutSlot(), new OutSlot(), new OutSlot(), new OutSlot()};
    private final Matrix identityMatrix = new Matrix();

    public VideoFrame processFrame(VideoFrame frame, int targetRotation) {
      if (!isEnabled() || frame == null) return null;
      VideoFrame.Buffer buf = frame.getBuffer();
      if (!(buf instanceof VideoFrame.TextureBuffer)) return null;
      try {
        Looper lp = Looper.myLooper();
        if (lp == null) return null;
        if (glHandler == null || glHandler.getLooper() != lp) {
          glHandler = new Handler(lp);
        }
        OutSlot slot = null;
        for (OutSlot s : pool) {
          if (!s.inUse) {
            slot = s;
            break;
          }
        }
        if (slot == null) return null;

        int normRot = ((targetRotation % 360) + 360) % 360;
        int upW = (normRot == 90 || normRot == 270) ? buf.getHeight() : buf.getWidth();
        int upH = (normRot == 90 || normRot == 270) ? buf.getWidth() : buf.getHeight();
        if (upW <= 0 || upH <= 0) return null;

        if (glDrawer == null) glDrawer = new GlRectDrawer();
        if (frameDrawer == null) frameDrawer = new VideoFrameDrawer();
        if (yuvConverter == null) yuvConverter = new YuvConverter();
        if (blurSession == null) blurSession = new GlBlurSession();

        if (!blurSession.beginFrame(upW, upH)) return null;

        VideoFrame rotated = new VideoFrame(buf, normRot, frame.getTimestampNs());
        frameDrawer.drawFrame(rotated, glDrawer, null, 0, 0, upW, upH);

        slot.fbo.setSize(upW, upH);
        blurSession.endFrameAndDrawToFbo(slot.fbo.getFrameBufferId(), upW, upH);

        final OutSlot chosen = slot;
        chosen.inUse = true;
        TextureBufferImpl outBuf = new TextureBufferImpl(
            upW, upH,
            VideoFrame.TextureBuffer.Type.RGB,
            chosen.fbo.getTextureId(),
            identityMatrix,
            glHandler,
            yuvConverter,
            () -> chosen.inUse = false
        );
        return new VideoFrame(outBuf, 0, frame.getTimestampNs());
      } catch (Throwable ignored) {
        return null;
      }
    }

    public void release() {
      Runnable r = () -> {
        try {
          if (blurSession != null) { blurSession.release(); blurSession = null; }
          if (frameDrawer != null) { frameDrawer.release(); frameDrawer = null; }
          if (glDrawer != null) { glDrawer.release(); glDrawer = null; }
          if (yuvConverter != null) { yuvConverter.release(); yuvConverter = null; }
          for (OutSlot s : pool) {
            s.fbo.release();
            s.inUse = false;
          }
        } catch (Throwable ignored) {}
      };
      if (glHandler != null && Looper.myLooper() != glHandler.getLooper()) {
        glHandler.post(r);
      } else {
        r.run();
      }
    }
  }
}
