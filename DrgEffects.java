package org.telegram.messenger;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.Theme;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

public class DrgEffects {
  private static final int[] NEON_COLORS = {0xFF2563EB, 0xFF00E5FF, 0xFF8B5CF6, 0xFF38BDF8, 0xFF2563EB};
  private static volatile float micLevel = 0f;
  private static volatile long lastMicMs = 0L;
  private static volatile boolean voicePillActive = false;
  private static volatile long lastEdgeTriggerMs = 0L;

  // ===== 1. REAL-TIME MIC AMPLITUDE FEED (for Live Voice Wave Pill) =====

  public static void feedPcmShorts(short[] pcm, int off, int count) {
    if (pcm == null || count <= 0) return;
    double sum = 0;
    int samples = 0;
    int step = Math.max(1, count / 64);
    int end = Math.min(pcm.length, off + count);
    for (int i = off; i < end; i += step) {
      double v = pcm[i] / 32768.0;
      sum += v * v;
      samples++;
    }
    if (samples > 0) {
      float rms = (float) Math.sqrt(sum / samples);
      onMicLevel(Math.min(1f, rms * 5.5f));
    }
  }

  public static void feedPcmBytes(byte[] b, int off, int len) {
    if (b == null || len < 2) return;
    double sum = 0;
    int samples = 0;
    int count = len / 2;
    int step = Math.max(1, count / 64);
    for (int i = 0; i < count; i += step) {
      int idx = off + i * 2;
      if (idx + 1 >= b.length) break;
      short s = (short) ((b[idx] & 0xFF) | (b[idx + 1] << 8));
      double v = s / 32768.0;
      sum += v * v;
      samples++;
    }
    if (samples > 0) {
      float rms = (float) Math.sqrt(sum / samples);
      onMicLevel(Math.min(1f, rms * 5.5f));
    }
  }

  public static void feedPcmByteBuffer(ByteBuffer buf, int len) {
    if (buf == null || len < 2) return;
    try {
      buf.order(ByteOrder.LITTLE_ENDIAN);
      int count = len / 2;
      int step = Math.max(1, count / 64);
      double sum = 0;
      int samples = 0;
      for (int i = 0; i < count; i += step) {
        short s = buf.getShort(i * 2);
        double v = s / 32768.0;
        sum += v * v;
        samples++;
      }
      if (samples > 0) {
        float rms = (float) Math.sqrt(sum / samples);
        onMicLevel(Math.min(1f, rms * 5.5f));
      }
    } catch (Throwable ignored) {}
  }

  private static void onMicLevel(float level) {
    micLevel = micLevel * 0.45f + level * 0.55f;
    lastMicMs = SystemClock.uptimeMillis();
    if (!voicePillActive && DrgPluginManager.inChatScreen) {
      voicePillActive = true;
      DrgPluginManager.H.post(DrgEffects::showVoiceWavePill);
    }
  }

  private static void showVoiceWavePill() {
    try {
      View root = DrgPluginManager.currentRootView;
      if (!(root instanceof ViewGroup)) { voicePillActive = false; return; }
      final ViewGroup vg = (ViewGroup) root;
      View existing = vg.findViewWithTag("drg_voice_pill");
      if (existing != null) {
        existing.bringToFront();
        existing.invalidate();
        return;
      }
      final VoiceWavePillView pill = new VoiceWavePillView(vg.getContext());
      pill.setTag("drg_voice_pill");
      pill.setClickable(false);
      pill.setFocusable(false);
      FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
          AndroidUtilities.dp(178), AndroidUtilities.dp(46),
          Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
      );
      lp.bottomMargin = AndroidUtilities.dp(132);
      if (Build.VERSION.SDK_INT >= 21) pill.setElevation(AndroidUtilities.dp(12));
      vg.addView(pill, lp);
      pill.bringToFront();
    } catch (Throwable ignored) {
      voicePillActive = false;
    }
  }

  private static class VoiceWavePillView extends View {
    private static final int BARS = 17;
    private final float[] levels = new float[BARS];
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint auraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix mat = new Matrix();
    private SweepGradient rimGrad;
    private LinearGradient barGrad;
    private float fade = 0f;
    private int lastW = -1;

    VoiceWavePillView(Context ctx) {
      super(ctx);
      rimPaint.setStyle(Paint.Style.STROKE);
      rimPaint.setStrokeWidth(AndroidUtilities.dpf2(1.6f));
      barPaint.setStyle(Paint.Style.FILL);
      barPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override
    protected void onDraw(Canvas c) {
      int w = getWidth(), h = getHeight();
      if (w <= 0 || h <= 0) return;

      long idle = SystemClock.uptimeMillis() - lastMicMs;
      boolean alive = idle < 420L && DrgPluginManager.inChatScreen;
      if (alive) {
        fade = Math.min(1f, fade + 0.16f);
      } else {
        fade = Math.max(0f, fade - 0.14f);
        if (fade <= 0.01f) {
          voicePillActive = false;
          ViewParent vp = getParent();
          if (vp instanceof ViewGroup) ((ViewGroup) vp).removeView(this);
          return;
        }
      }

      // Shift wave samples symmetrically from center outward
      float cur = alive ? Math.max(0.08f, micLevel) : 0.04f;
      int mid = BARS / 2;
      for (int i = 0; i < mid; i++) {
        levels[i] = levels[i] * 0.55f + levels[i + 1] * 0.45f;
        levels[BARS - 1 - i] = levels[BARS - 1 - i] * 0.55f + levels[BARS - 2 - i] * 0.45f;
      }
      levels[mid] = levels[mid] * 0.35f + cur * 0.65f;

      if (w != lastW || rimGrad == null) {
        lastW = w;
        rimGrad = new SweepGradient(w * 0.5f, h * 0.5f, NEON_COLORS, null);
        barGrad = new LinearGradient(AndroidUtilities.dp(18), 0, w - AndroidUtilities.dp(18), 0,
            new int[]{0xFF3B82F6, 0xFF00E5FF, 0xFF8B5CF6, 0xFF38BDF8}, null, Shader.TileMode.CLAMP);
      }

      float pad = AndroidUtilities.dpf2(1.5f);
      rf.set(pad, pad, w - pad, h - pad);
      float rad = rf.height() * 0.5f;

      int alpha255 = (int) (255 * fade);
      // 1. Dark frosted glass pill
      bgPaint.setColor(0xE80B101D);
      bgPaint.setAlpha((int) (235 * fade));
      c.drawRoundRect(rf, rad, rad, bgPaint);

      // 2. Soft breathing blue-cyan inner aurora
      float t = (SystemClock.uptimeMillis() % 2800L) / 2800f;
      float auraX = w * (0.35f + 0.30f * (float) Math.sin(t * Math.PI * 2.0));
      auraPaint.setShader(new RadialGradient(auraX, h * 0.5f, w * 0.55f,
          new int[]{Color.argb((int) (78 * fade), 0x25, 0x63, 0xEB),
                    Color.argb((int) (45 * fade), 0x00, 0xE5, 0xFF),
                    0x00000000},
          new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
      c.drawRoundRect(rf, rad, rad, auraPaint);

      // 3. Rotating neon rim
      mat.setRotate(t * 360f, w * 0.5f, h * 0.5f);
      rimGrad.setLocalMatrix(mat);
      rimPaint.setShader(rimGrad);
      rimPaint.setAlpha((int) (215 * fade));
      c.drawRoundRect(rf, rad, rad, rimPaint);

      // 4. Live 17-bar waveform
      barPaint.setShader(barGrad);
      barPaint.setAlpha(alpha255);
      float barW = AndroidUtilities.dpf2(3.0f);
      float gap = AndroidUtilities.dpf2(4.4f);
      float totalW = BARS * barW + (BARS - 1) * gap;
      float startX = (w - totalW) * 0.5f;
      float cy = h * 0.5f;
      float maxBarH = h * 0.62f;
      float minBarH = AndroidUtilities.dpf2(4.5f);
      float wavePhase = (SystemClock.uptimeMillis() % 1100L) / 1100f * (float) (Math.PI * 2.0);

      for (int i = 0; i < BARS; i++) {
        float env = (float) Math.sin(Math.PI * (i + 1) / (BARS + 1));
        float ripple = 0.85f + 0.15f * (float) Math.sin(wavePhase + i * 0.7f);
        float bh = minBarH + (maxBarH - minBarH) * Math.min(1f, levels[i] * env * ripple * 1.25f);
        float x = startX + i * (barW + gap);
        RectF br = new RectF(x, cy - bh * 0.5f, x + barW, cy + bh * 0.5f);
        c.drawRoundRect(br, barW * 0.5f, barW * 0.5f, barPaint);
      }

      if (isAttachedToWindow()) postInvalidateDelayed(33L);
    }
  }

  // ===== 2. ANIMATED NEON BORDER AROUND CHAT MESSAGE INPUT =====

  private static void collectViews(View v, List<View> out) {
    if (v == null) return;
    out.add(v);
    if (v instanceof ViewGroup) {
      ViewGroup vg = (ViewGroup) v;
      for (int i = 0; i < vg.getChildCount(); i++) collectViews(vg.getChildAt(i), out);
    }
  }

  public static void attachChatInputGlow(final View chatRoot) {
    if (!(chatRoot instanceof ViewGroup)) return;
    DrgPluginManager.H.postDelayed(() -> {
      try {
        if (!chatRoot.isAttachedToWindow()) return;
        List<View> all = new ArrayList<>();
        collectViews(chatRoot, all);
        ViewGroup enterView = null;
        for (View v : all) {
          if (v instanceof ViewGroup && v.getClass().getSimpleName().contains("ChatActivityEnterView")) {
            enterView = (ViewGroup) v;
            break;
          }
        }
        if (enterView == null) return;
        if (enterView.findViewWithTag("drg_input_glow") != null) return;

        final ViewGroup fEnter = enterView;
        InputGlowOverlay overlay = new InputGlowOverlay(fEnter.getContext(), fEnter);
        overlay.setTag("drg_input_glow");
        overlay.setClickable(false);
        overlay.setFocusable(false);
        fEnter.addView(overlay, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
      } catch (Throwable ignored) {}
    }, 260L);
  }

  private static class InputGlowOverlay extends View {
    private final ViewGroup enterView;
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix mat = new Matrix();
    private final int[] myLoc = new int[2], boxLoc = new int[2];
    private SweepGradient grad;
    private float lastCx = -1, lastCy = -1;
    private EditText cachedEt;
    private View cachedBox;

    InputGlowOverlay(Context ctx, ViewGroup enterView) {
      super(ctx);
      this.enterView = enterView;
      haloPaint.setStyle(Paint.Style.STROKE);
      haloPaint.setStrokeWidth(AndroidUtilities.dpf2(4.2f));
      rimPaint.setStyle(Paint.Style.STROKE);
      rimPaint.setStrokeWidth(AndroidUtilities.dpf2(1.55f));
    }

    private void resolveTarget() {
      if (cachedEt != null && cachedEt.isAttachedToWindow() && cachedBox != null && cachedBox.isAttachedToWindow()) return;
      cachedEt = null;
      cachedBox = null;
      List<View> all = new ArrayList<>();
      collectViews(enterView, all);
      for (View v : all) {
        if (v instanceof EditText && v.getVisibility() == View.VISIBLE) {
          cachedEt = (EditText) v;
          break;
        }
      }
      if (cachedEt == null) return;
      View cur = cachedEt;
      View best = cachedEt;
      int ew = enterView.getWidth();
      for (int k = 0; k < 4 && cur.getParent() instanceof View; k++) {
        View p = (View) cur.getParent();
        if (p == enterView) break;
        int pw = p.getWidth(), ph = p.getHeight();
        if (pw > 0 && ph >= AndroidUtilities.dp(36) && ph <= AndroidUtilities.dp(170) && (ew <= 0 || pw <= ew - AndroidUtilities.dp(4))) {
          best = p;
        }
        cur = p;
      }
      cachedBox = best;
    }

    @Override
    protected void onDraw(Canvas c) {
      if (!isAttachedToWindow()) return;
      resolveTarget();
      if (cachedEt == null || cachedBox == null || !cachedEt.isShown() || !cachedBox.isShown()) {
        postInvalidateDelayed(350L);
        return;
      }
      int bw = cachedBox.getWidth(), bh = cachedBox.getHeight();
      if (bw < AndroidUtilities.dp(80) || bh < AndroidUtilities.dp(30) || bh > AndroidUtilities.dp(180)) {
        postInvalidateDelayed(250L);
        return;
      }
      getLocationInWindow(myLoc);
      cachedBox.getLocationInWindow(boxLoc);
      float x = boxLoc[0] - myLoc[0];
      float y = boxLoc[1] - myLoc[1];
      if (y < -AndroidUtilities.dp(10) || y > getHeight()) {
        postInvalidateDelayed(250L);
        return;
      }

      float ins = AndroidUtilities.dpf2(1.2f);
      rf.set(x + ins, y + ins, x + bw - ins, y + bh - ins);
      float rad = Math.min(AndroidUtilities.dpf2(23f), rf.height() * 0.5f);
      float cx = rf.centerX(), cy = rf.centerY();

      if (grad == null || Math.abs(cx - lastCx) > 4f || Math.abs(cy - lastCy) > 4f) {
        lastCx = cx; lastCy = cy;
        grad = new SweepGradient(cx, cy, NEON_COLORS, null);
      }

      boolean focused = cachedEt.hasFocus() || (cachedEt.getText() != null && cachedEt.getText().length() > 0);
      boolean dark = Theme.isCurrentThemeDark();
      float deg = ((SystemClock.uptimeMillis() % 4200L) / 4200f) * 360f;
      mat.setRotate(deg, cx, cy);
      grad.setLocalMatrix(mat);

      haloPaint.setShader(grad);
      haloPaint.setAlpha(focused ? (dark ? 58 : 34) : (dark ? 22 : 14));
      c.drawRoundRect(rf, rad, rad, haloPaint);

      rimPaint.setShader(grad);
      rimPaint.setAlpha(focused ? (dark ? 220 : 175) : (dark ? 95 : 68));
      c.drawRoundRect(rf, rad, rad, rimPaint);

      postInvalidateDelayed(focused ? 33L : 66L);
    }
  }

  // ===== 3. SCREEN EDGE GLOW ON INCOMING / OUTGOING MESSAGE =====

  public static void onUpdates(int a, ArrayList<TLRPC.Update> ups) {
    if (ups == null || a != UserConfig.selectedAccount || !DrgPluginManager.startupUiReady) return;
    try {
      for (int i = 0; i < ups.size(); i++) {
        TLRPC.Update u = ups.get(i);
        if (u == null) continue;
        String cn = u.getClass().getSimpleName();
        if (cn.contains("updateNewMessage") || cn.contains("updateNewChannelMessage")) {
          Object mo = u.getClass().getField("message").get(u);
          if (mo instanceof TLRPC.Message && !((TLRPC.Message) mo).out) {
            triggerEdgeGlow(0);
            return;
          }
        }
      }
    } catch (Throwable ignored) {}
  }

  public static void triggerEdgeGlow(final int mode) {
    long now = SystemClock.uptimeMillis();
    long cooldown = (mode == 0) ? 1800L : 700L;
    if (now - lastEdgeTriggerMs < cooldown) return;
    lastEdgeTriggerMs = now;

    DrgPluginManager.H.post(() -> {
      try {
        View root = DrgPluginManager.currentRootView;
        if (!(root instanceof ViewGroup)) return;
        ViewGroup vg = (ViewGroup) root;
        View old = vg.findViewWithTag("drg_edge_glow");
        if (old instanceof EdgeGlowView) {
          ((EdgeGlowView) old).restart(mode);
          old.bringToFront();
          return;
        }
        EdgeGlowView gv = new EdgeGlowView(vg.getContext(), mode);
        gv.setTag("drg_edge_glow");
        gv.setClickable(false);
        gv.setFocusable(false);
        vg.addView(gv, new FrameLayout.LayoutParams(-1, -1));
        gv.bringToFront();
      } catch (Throwable ignored) {}
    });
  }

  private static class EdgeGlowView extends View {
    private long startMs;
    private long durationMs;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimP = new Paint(Paint.ANTI_ALIAS_FLAG);

    EdgeGlowView(Context ctx, int mode) {
      super(ctx);
      rimP.setStyle(Paint.Style.STROKE);
      rimP.setStrokeWidth(AndroidUtilities.dpf2(2.4f));
      restart(mode);
    }

    void restart(int mode) {
      startMs = SystemClock.uptimeMillis();
      durationMs = (mode == 0) ? 1400L : 900L;
      invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
      int w = getWidth(), h = getHeight();
      if (w <= 0 || h <= 0) return;
      float pr = (SystemClock.uptimeMillis() - startMs) / (float) durationMs;
      if (pr >= 1f) {
        ViewParent vp = getParent();
        if (vp instanceof ViewGroup) ((ViewGroup) vp).removeView(this);
        return;
      }
      float env = (float) Math.sin(Math.PI * pr);
      float intensity = Theme.isCurrentThemeDark() ? 1f : 0.65f;
      int a1 = (int) (95 * env * intensity);
      int a2 = (int) (42 * env * intensity);

      int colA = Color.argb(a1, 0x25, 0x63, 0xEB);
      int colB = Color.argb(a2, 0x00, 0xE5, 0xFF);
      float band = AndroidUtilities.dp(24);

      // Top edge
      p.setShader(new LinearGradient(0, 0, 0, band, new int[]{colA, colB, 0}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
      c.drawRect(0, 0, w, band, p);
      // Bottom edge
      p.setShader(new LinearGradient(0, h, 0, h - band, new int[]{colA, colB, 0}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
      c.drawRect(0, h - band, w, h, p);
      // Left edge
      p.setShader(new LinearGradient(0, 0, band, 0, new int[]{colA, colB, 0}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
      c.drawRect(0, 0, band, h, p);
      // Right edge
      p.setShader(new LinearGradient(w, 0, w - band, 0, new int[]{colA, colB, 0}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
      c.drawRect(w - band, 0, w, h, p);

      // Delicate rotating neon perimeter hairline
      SweepGradient sg = new SweepGradient(w * 0.5f, h * 0.5f, NEON_COLORS, null);
      Matrix m = new Matrix();
      m.setRotate(pr * 270f, w * 0.5f, h * 0.5f);
      sg.setLocalMatrix(m);
      rimP.setShader(sg);
      rimP.setAlpha((int) (185 * env * intensity));
      float r = AndroidUtilities.dp(18);
      c.drawRoundRect(AndroidUtilities.dp(1), AndroidUtilities.dp(1), w - AndroidUtilities.dp(1), h - AndroidUtilities.dp(1), r, r, rimP);

      if (isAttachedToWindow()) postInvalidateDelayed(25L);
    }
  }

  // ===== 4. SUBTLE NEON GLASS RIM ON POPUP MENUS (DARK THEME) =====

  public static void stylePopupGlass(final ActionBarPopupWindow pw) {
    if (pw == null || Build.VERSION.SDK_INT < 23) return;
    DrgPluginManager.H.postDelayed(() -> {
      try {
        if (!Theme.isCurrentThemeDark()) return;
        View cv = pw.getContentView();
        if (cv == null || cv.getForeground() != null) return;
        final int pad = AndroidUtilities.dp(7);
        cv.setForeground(new Drawable() {
          private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
          private final RectF rf = new RectF();
          {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(AndroidUtilities.dpf2(1.1f));
          }
          @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= pad * 2 || b.height() <= pad * 2) return;
            rf.set(b.left + pad, b.top + pad, b.right - pad, b.bottom - pad);
            p.setShader(new LinearGradient(rf.left, rf.top, rf.right, rf.bottom,
                new int[]{0x443B82F6, 0x3300E5FF, 0x268B5CF6}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(rf, AndroidUtilities.dp(12), AndroidUtilities.dp(12), p);
          }
          @Override public void setAlpha(int a) { p.setAlpha(a); }
          @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
          @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        });
      } catch (Throwable ignored) {}
    }, 30L);
  }
}
