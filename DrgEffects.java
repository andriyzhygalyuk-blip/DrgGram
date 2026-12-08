package org.telegram.messenger;

import android.annotation.TargetApi;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.widget.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ChatActivityEnterView;
import org.telegram.ui.Components.ChatActivityEnterViewAnimatedIconView;
import org.telegram.ui.Components.CrossOutDrawable;
import org.telegram.ui.Components.RLottieDrawable;
import org.telegram.ui.Components.ReplaceableIconDrawable;
import org.telegram.ui.LaunchActivity;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

public class DrgEffects {
  public static final int[] DEEP_BLUE_COLORS = {
      0xFF040D29, 0xFF0C266E, 0xFF153E9E, 0xFF0B2261, 0xFF040D29
  };
  // Gemini Live volumetric aurora palette: pitch obsidian -> deep sapphire -> Gemini cobalt -> radiant sky-cyan
  private static final int[] GEMINI_BASE_COLORS = {
      0xFF02040B, 0xFF040A1A, 0xFF0C2259, 0xFF1C4FC7, 0xFF2F73F5
  };
  private static final float[] GEMINI_BASE_POS = {
      0.00f, 0.30f, 0.56f, 0.80f, 1.00f
  };
  private static final int[] GEMINI_AURORA_COLORS = {
      0xDC458FFF, 0xA82463EB, 0x4810328C, 0x00020714
  };
  private static final float[] GEMINI_AURORA_POS = {
      0.00f, 0.42f, 0.74f, 1.00f
  };
  private static final int[] GEMINI_CYAN_COLORS = {
      0xD88DD4FF, 0x9E4FA4FF, 0x402568EB, 0x00061742
  };
  private static final float[] GEMINI_CYAN_POS = {
      0.00f, 0.38f, 0.72f, 1.00f
  };
  private static final int[] GEMINI_INDIGO_COLORS = {
      0x9C5E7DFF, 0x563554E6, 0x00040C29
  };
  private static final float[] GEMINI_INDIGO_POS = {
      0.00f, 0.50f, 1.00f
  };
  private static final int[] GEMINI_PRESS_COLORS = {
      0x7A9AD8FF, 0x363B82F6, 0x00000000
  };
  private static final float[] GEMINI_PRESS_POS = {
      0.00f, 0.52f, 1.00f
  };
  private static final PorterDuffColorFilter WHITE_ICON_FILTER =
      new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN);
  private static final ColorMatrixColorFilter WHITE_SOLID_FILTER =
      new ColorMatrixColorFilter(new float[]{
          0f, 0f, 0f, 0f, 255f,
          0f, 0f, 0f, 0f, 255f,
          0f, 0f, 0f, 0f, 255f,
          0f, 0f, 0f, 2.5f, 0f
      });

  private static volatile float micLevel = 0f;
  private static volatile long lastMicMs = 0L;
  private static volatile long lastRecordCircleDrawMs = 0L;
  private static volatile long lastSendButtonDrawMs = 0L;
  private static volatile float lastSendButtonVis = 0f;
  private static volatile boolean chatListScrolling = false;
  private static volatile WeakReference<InputGlowOverlay> activeInputOverlay = new WeakReference<>(null);
  private static volatile WeakReference<View> activeSendView = new WeakReference<>(null);
  private static final Set<View> hookedScrollLists = Collections.newSetFromMap(new WeakHashMap<>());
  private static volatile long lastMsgGlowMs = 0L;
  private static volatile long lastOutTriggerMs = 0L;
  private static volatile long lastVoiceWakeMs = 0L;
  private static volatile long suppressGlowUntilMs = 0L;
  private static volatile int lastTrackedAcc = -1;
  private static volatile WeakReference<EdgeLineView> activeEdgeView = new WeakReference<>(null);
  private static final Set<String> seenMsgKeys = Collections.synchronizedSet(new LinkedHashSet<>());

  // ===== TILT / GYRO GEMINI AURORA ENGINE =====
  private static final Object tiltLock = new Object();
  private static SensorManager tiltSm;
  private static Sensor tiltSensor;
  private static boolean tiltUsingGravity = false;
  private static int tiltRefCount = 0;
  private static volatile float targetTiltX = 0.0f;
  private static volatile float targetTiltY = 0.0f;
  private static volatile boolean tiltHasReading = false;
  private static float smoothTiltX = 0.0f;
  private static float smoothTiltY = 0.0f;
  private static long lastTiltStepMs = 0L;

  private static final SensorEventListener tiltListener = new SensorEventListener() {
    @Override
    public void onSensorChanged(SensorEvent e) {
      if (e == null || e.values == null || e.values.length < 3) return;
      float gx = e.values[0];
      float gy = e.values[1];
      float nx = Math.max(-1f, Math.min(1f, -gx / 4.8f));
      float ny = Math.max(-1f, Math.min(1f, (gy - 5.2f) / 4.8f));
      float k = tiltUsingGravity ? 0.34f : 0.18f;
      targetTiltX = targetTiltX + (nx - targetTiltX) * k;
      targetTiltY = targetTiltY + (ny - targetTiltY) * k;
      tiltHasReading = true;
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
  };

  private static void acquireTiltSensor(Context ctx) {
    if (ctx == null) return;
    synchronized (tiltLock) {
      tiltRefCount++;
      if (tiltRefCount > 1 && tiltSm != null && tiltSensor != null) return;
      try {
        Context appCtx = ctx.getApplicationContext();
        tiltSm = (SensorManager) appCtx.getSystemService(Context.SENSOR_SERVICE);
        if (tiltSm == null) return;
        tiltSensor = tiltSm.getDefaultSensor(Sensor.TYPE_GRAVITY);
        tiltUsingGravity = (tiltSensor != null);
        if (tiltSensor == null) {
          tiltSensor = tiltSm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }
        if (tiltSensor != null) {
          tiltSm.registerListener(tiltListener, tiltSensor, SensorManager.SENSOR_DELAY_UI);
        }
      } catch (Throwable ignored) {}
    }
  }

  private static void releaseTiltSensor() {
    synchronized (tiltLock) {
      if (tiltRefCount > 0) tiltRefCount--;
      if (tiltRefCount == 0 && tiltSm != null) {
        try {
          tiltSm.unregisterListener(tiltListener);
        } catch (Throwable ignored) {}
      }
    }
  }

  private static void stepTiltSmoothing(long now) {
    if (now - lastTiltStepMs < 16L) return;
    lastTiltStepMs = now;
    if (tiltHasReading) {
      smoothTiltX += (targetTiltX - smoothTiltX) * 0.24f;
      smoothTiltY += (targetTiltY - smoothTiltY) * 0.24f;
    } else {
      float p = (now % 5200L) / 5200f;
      smoothTiltX = (float) Math.sin(p * Math.PI * 2.0) * 0.35f;
      smoothTiltY = (float) Math.cos(p * Math.PI * 2.0) * 0.25f;
    }
  }

  private static final Paint rcFillP = new Paint(Paint.ANTI_ALIAS_FLAG);
  private static final Paint rcAuroraP = new Paint(Paint.ANTI_ALIAS_FLAG);
  private static final Paint rcCyanP = new Paint(Paint.ANTI_ALIAS_FLAG);
  private static final Paint rcIndigoP = new Paint(Paint.ANTI_ALIAS_FLAG);
  private static final Paint rcPressP = new Paint(Paint.ANTI_ALIAS_FLAG);
  private static final Paint whiteLayerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private static final Paint whiteDirectPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  private static final Paint whiteBitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  private static final Matrix orbShaderMat = new Matrix();
  private static final LinearGradient GEMINI_BASE_SHADER = new LinearGradient(
      -1f, 0f, 1f, 0f, GEMINI_BASE_COLORS, GEMINI_BASE_POS, Shader.TileMode.CLAMP);
  private static final RadialGradient GEMINI_AURORA_SHADER = new RadialGradient(
      0f, 0f, 1f, GEMINI_AURORA_COLORS, GEMINI_AURORA_POS, Shader.TileMode.CLAMP);
  private static final RadialGradient GEMINI_CYAN_SHADER = new RadialGradient(
      0f, 0f, 1f, GEMINI_CYAN_COLORS, GEMINI_CYAN_POS, Shader.TileMode.CLAMP);
  private static final RadialGradient GEMINI_INDIGO_SHADER = new RadialGradient(
      0f, 0f, 1f, GEMINI_INDIGO_COLORS, GEMINI_INDIGO_POS, Shader.TileMode.CLAMP);
  private static final RadialGradient GEMINI_PRESS_SHADER = new RadialGradient(
      0f, 0f, 1f, GEMINI_PRESS_COLORS, GEMINI_PRESS_POS, Shader.TileMode.CLAMP);
  static {
    rcFillP.setStyle(Paint.Style.FILL);
    rcAuroraP.setStyle(Paint.Style.FILL);
    rcCyanP.setStyle(Paint.Style.FILL);
    rcIndigoP.setStyle(Paint.Style.FILL);
    rcPressP.setStyle(Paint.Style.FILL);
    whiteLayerPaint.setColorFilter(WHITE_SOLID_FILTER);
    whiteDirectPaint.setColorFilter(WHITE_ICON_FILTER);
    whiteBitmapPaint.setColorFilter(WHITE_SOLID_FILTER);
  }

  // ===== 1. REAL-TIME MIC AMPLITUDE FEED -> PULSING PERIMETER CONTOURS =====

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
      onMicLevel(Math.min(1f, rms * 5.8f));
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
      onMicLevel(Math.min(1f, rms * 5.8f));
    }
  }

  public static void feedPcmByteBuffer(ByteBuffer buf, int len) {
    if (buf == null || len < 2) return;
    ByteOrder prevOrder = buf.order();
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
        onMicLevel(Math.min(1f, rms * 5.8f));
      }
    } catch (Throwable ignored) {
    } finally {
      try { buf.order(prevOrder); } catch (Throwable ignored) {}
    }
  }

  private static void onMicLevel(float level) {
    micLevel = micLevel * 0.40f + level * 0.60f;
    long now = SystemClock.uptimeMillis();
    lastMicMs = now;
    if (!DrgPluginManager.inChatScreen) return;

    EdgeLineView ev = activeEdgeView.get();
    if (ev != null && ev.isAttachedToWindow() && ev.getVisibility() == View.VISIBLE) {
      ev.postInvalidate();
    } else if (now - lastVoiceWakeMs > 120L) {
      lastVoiceWakeMs = now;
      DrgPluginManager.H.post(() -> {
        try {
          EdgeLineView gv = obtainEdgeView();
          if (gv != null) gv.wakeVoice();
        } catch (Throwable ignored) {}
      });
    }
  }

  // ===== 2. CHAT INPUT BORDER + GEMINI LIVE TILT-REACTIVE AURORA BUTTONS =====

  private static void collectViews(View v, List<View> out) {
    if (v == null) return;
    out.add(v);
    if (v instanceof ViewGroup) {
      ViewGroup vg = (ViewGroup) v;
      for (int i = 0; i < vg.getChildCount(); i++) collectViews(vg.getChildAt(i), out);
    }
  }

  private static int countViewTree(View v) {
    if (v == null) return 0;
    if (!(v instanceof ViewGroup)) return 1;
    ViewGroup vg = (ViewGroup) v;
    int n = 1;
    for (int i = 0, c = vg.getChildCount(); i < c; i++) {
      n += countViewTree(vg.getChildAt(i));
    }
    return n;
  }

  private static boolean isClassOrSuper(Class<?> cls, String namePart) {
    while (cls != null && cls != Object.class) {
      if (cls.getSimpleName().contains(namePart)) return true;
      cls = cls.getSuperclass();
    }
    return false;
  }

  private static boolean isDescendantOf(View v, View ancestor) {
    if (v == null || ancestor == null) return false;
    View cur = v;
    while (cur != null) {
      if (cur == ancestor) return true;
      ViewParent p = cur.getParent();
      cur = (p instanceof View) ? (View) p : null;
    }
    return false;
  }

  private static float getEffectiveAlpha(View v, View stopAt) {
    float a = 1f;
    View cur = v;
    while (cur != null) {
      if (cur.getVisibility() != View.VISIBLE) return 0f;
      a *= cur.getAlpha();
      if (a < 0.008f) return 0f;
      if (cur == stopAt) break;
      ViewParent p = cur.getParent();
      cur = (p instanceof View) ? (View) p : null;
    }
    return Math.min(1f, a);
  }

  private static float getEffectiveScale(View v, View stopAt) {
    float sx = 1f, sy = 1f;
    View cur = v;
    while (cur != null) {
      sx *= cur.getScaleX();
      sy *= cur.getScaleY();
      if (sx < 0.008f || sy < 0.008f) return 0f;
      if (cur == stopAt) break;
      ViewParent p = cur.getParent();
      cur = (p instanceof View) ? (View) p : null;
    }
    return Math.min(1f, Math.min(sx, sy));
  }

  private static boolean isEffectivelyVisible(View v, View stopAt) {
    return getEffectiveAlpha(v, stopAt) >= 0.008f && getEffectiveScale(v, stopAt) >= 0.008f;
  }

  private static void attachOverlaysNow(View chatRoot) {
    try {
      if (!(chatRoot instanceof ViewGroup)) return;
      ViewGroup rootVg = (ViewGroup) chatRoot;

      View oldVoice = rootVg.findViewWithTag("drg_voice_circle_aura");
      if (oldVoice != null) rootVg.removeView(oldVoice);
      View oldRc = rootVg.findViewWithTag("drg_record_orb_overlay");
      if (oldRc != null) rootVg.removeView(oldRc);

      List<View> all = new ArrayList<>();
      collectViews(rootVg, all);
      ViewGroup enterView = null;
      androidx.recyclerview.widget.RecyclerView bestList = null;
      for (View v : all) {
        if (enterView == null && v instanceof ChatActivityEnterView) {
          enterView = (ViewGroup) v;
        }
        if (v instanceof androidx.recyclerview.widget.RecyclerView) {
          if (bestList == null || v.getHeight() > bestList.getHeight()) {
            bestList = (androidx.recyclerview.widget.RecyclerView) v;
          }
        }
      }
      if (bestList != null && hookedScrollLists.add(bestList)) {
        bestList.addOnScrollListener(new androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
          @Override
          public void onScrollStateChanged(androidx.recyclerview.widget.RecyclerView rv, int newState) {
            boolean scrolling = (newState != androidx.recyclerview.widget.RecyclerView.SCROLL_STATE_IDLE);
            if (chatListScrolling == scrolling) return;
            chatListScrolling = scrolling;
            if (!scrolling) {
              InputGlowOverlay ov = activeInputOverlay.get();
              if (ov != null && ov.isAttachedToWindow()) ov.invalidate();
              View sv = activeSendView.get();
              if (sv != null && sv.isAttachedToWindow() && sv.getVisibility() == View.VISIBLE) sv.invalidate();
              for (View dv : directOrbViews) {
                if (dv != null && dv.isAttachedToWindow() && dv.getVisibility() == View.VISIBLE) dv.invalidate();
              }
            }
          }
        });
      }
      if (enterView == null) return;

      final ViewGroup fEnter = enterView;
      View ex = fEnter.findViewWithTag("drg_input_glow");
      if (ex != null) {
        ex.bringToFront();
        return;
      }

      InputGlowOverlay overlay = new InputGlowOverlay(fEnter.getContext(), fEnter);
      overlay.setTag("drg_input_glow");
      overlay.setClickable(false);
      overlay.setFocusable(false);
      if (Build.VERSION.SDK_INT >= 21) overlay.setElevation(AndroidUtilities.dp(12));
      fEnter.addView(overlay, new FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT
      ));
      overlay.bringToFront();

      fEnter.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
        @Override public void onChildViewAdded(View p, View ch) {
          View ov = fEnter.findViewWithTag("drg_input_glow");
          if (ov != null && ov != ch) ov.bringToFront();
        }
        @Override public void onChildViewRemoved(View p, View ch) {}
      });
    } catch (Throwable ignored) {}
  }

  public static void attachChatInputGlow(final View chatRoot) {
    if (!(chatRoot instanceof ViewGroup)) return;
    attachOverlaysNow(chatRoot);
    chatRoot.post(() -> attachOverlaysNow(chatRoot));
    for (int delay : new int[]{120, 350}) {
      DrgPluginManager.H.postDelayed(() -> {
        if (chatRoot.isAttachedToWindow()) attachOverlaysNow(chatRoot);
      }, delay);
    }
  }

  public static void notifyInputBarTransition() {
    InputGlowOverlay ov = activeInputOverlay.get();
    if (ov != null && ov.isAttachedToWindow()) {
      ov.markViewsDirtyAndBoost(450L);
    }
  }

  private static boolean isPureBackgroundDrawable(Drawable d) {
    if (d == null) return true;
    if (d instanceof GradientDrawable || d instanceof ShapeDrawable || d instanceof ColorDrawable) return true;
    if (Build.VERSION.SDK_INT >= 21 && d instanceof RippleDrawable) return true;
    String cn = d.getClass().getSimpleName();
    return cn.contains("Blur") || cn.contains("Selector");
  }

  private static Drawable extractIconDrawable(Drawable d) {
    if (d == null) return null;
    if (d instanceof ReplaceableIconDrawable) {
      Drawable inner = ((ReplaceableIconDrawable) d).getIcon();
      if (inner != null) d = inner;
    }
    if (d instanceof RLottieDrawable || d instanceof BitmapDrawable) return d;
    if (d.getClass().getSimpleName().contains("CombinedDrawable")) {
      try {
        Method gm = d.getClass().getMethod("getIcon");
        Object ic = gm.invoke(d);
        if (ic instanceof Drawable) return (Drawable) ic;
      } catch (Throwable ignored) {}
    }
    return isPureBackgroundDrawable(d) ? null : d;
  }

  private static int saveWhiteLayer(Canvas c, float cx, float cy, float halfSize, int alpha) {
    whiteLayerPaint.setAlpha(Math.max(0, Math.min(255, alpha)));
    float l = cx - halfSize;
    float t = cy - halfSize;
    float r = cx + halfSize;
    float b = cy + halfSize;
    if (Build.VERSION.SDK_INT >= 21) {
      return c.saveLayer(l, t, r, b, whiteLayerPaint);
    }
    return c.saveLayer(l, t, r, b, whiteLayerPaint, Canvas.ALL_SAVE_FLAG);
  }

  private static boolean drawSingleIconWhite(Canvas c, Drawable icon, float orbCx, float orbCy, float scale, float maxIconSize, int alphaInt) {
    if (icon == null || alphaInt <= 1) return false;
    Rect drawB = icon.getBounds();
    int oldL = 0, oldT = 0, oldR = 0, oldBtm = 0;
    boolean tempBounds = false;
    if (drawB.width() <= 0 || drawB.height() <= 0) {
      oldL = drawB.left; oldT = drawB.top; oldR = drawB.right; oldBtm = drawB.bottom;
      int iw = icon.getIntrinsicWidth() > 0 ? icon.getIntrinsicWidth() : AndroidUtilities.dp(24);
      int ih = icon.getIntrinsicHeight() > 0 ? icon.getIntrinsicHeight() : AndroidUtilities.dp(24);
      icon.setBounds(0, 0, iw, ih);
      drawB = icon.getBounds();
      tempBounds = true;
    }
    float fitScale = 1f;
    float maxDim = Math.max(drawB.width(), drawB.height());
    if (maxIconSize > 0f && maxDim > maxIconSize) {
      fitScale = maxIconSize / maxDim;
    }
    float totalScale = scale * fitScale;
    int clampedAlpha = Math.max(0, Math.min(255, alphaInt));

    if (icon instanceof RLottieDrawable) {
      whiteDirectPaint.setAlpha(clampedAlpha);
      int sc = c.save();
      c.translate(orbCx, orbCy);
      if (Math.abs(totalScale - 1f) > 0.005f) c.scale(totalScale, totalScale);
      c.translate(-drawB.exactCenterX(), -drawB.exactCenterY());
      ((RLottieDrawable) icon).draw(c, whiteDirectPaint);
      c.restoreToCount(sc);
    } else if (icon instanceof BitmapDrawable) {
      Bitmap bmp = ((BitmapDrawable) icon).getBitmap();
      if (bmp != null && !bmp.isRecycled()) {
        whiteBitmapPaint.setAlpha(clampedAlpha);
        int sc = c.save();
        c.translate(orbCx, orbCy);
        if (Math.abs(totalScale - 1f) > 0.005f) c.scale(totalScale, totalScale);
        c.translate(-drawB.exactCenterX(), -drawB.exactCenterY());
        c.drawBitmap(bmp, null, drawB, whiteBitmapPaint);
        c.restoreToCount(sc);
      }
    } else {
      float halfLayer = Math.max(AndroidUtilities.dp(22), maxDim * totalScale * 0.65f + AndroidUtilities.dp(4));
      int sc = saveWhiteLayer(c, orbCx, orbCy, halfLayer, clampedAlpha);
      c.translate(orbCx, orbCy);
      if (Math.abs(totalScale - 1f) > 0.005f) c.scale(totalScale, totalScale);
      c.translate(-drawB.exactCenterX(), -drawB.exactCenterY());
      icon.draw(c);
      c.restoreToCount(sc);
    }

    if (tempBounds) icon.setBounds(oldL, oldT, oldR, oldBtm);
    return true;
  }

  private static boolean drawCenteredIcons(Canvas c, View v, View stopAt, float orbCx, float orbCy, float orbAlpha, float orbR) {
    if (!isEffectivelyVisible(v, stopAt)) return false;
    if (v instanceof ImageView) {
      ImageView iv = (ImageView) v;
      Drawable icon = null;
      if (iv instanceof ChatActivityEnterViewAnimatedIconView) {
        try {
          if (((ChatActivityEnterViewAnimatedIconView) iv).isFormatMode()) {
            icon = iv.getContext().getResources().getDrawable(R.drawable.msg_edit);
          }
        } catch (Throwable ignored) {}
      }
      if (icon == null) {
        icon = extractIconDrawable(iv.getDrawable());
      }
      if (icon == null) return false;

      float effScale = Math.min(v.getScaleX(), v.getScaleY());
      int aInt = Math.round(255f * Math.min(1f, v.getAlpha() * orbAlpha));
      return drawSingleIconWhite(c, icon, orbCx, orbCy, effScale, orbR * 1.62f, aInt);
    } else if (v instanceof ViewGroup) {
      ViewGroup vg = (ViewGroup) v;
      boolean drew = false;
      for (int i = 0; i < vg.getChildCount(); i++) {
        if (drawCenteredIcons(c, vg.getChildAt(i), stopAt, orbCx, orbCy, orbAlpha, orbR)) drew = true;
      }
      return drew;
    }
    return false;
  }

  private static void drawSendArrowFallback(Canvas c, Context ctx, float cx, float cy, int alpha) {
    try {
      int rid = ctx.getResources().getIdentifier("send_plane_24", "drawable", ctx.getPackageName());
      if (rid == 0) rid = R.drawable.msg_send;
      Drawable sd = ctx.getResources().getDrawable(rid);
      if (sd != null) {
        Drawable m = sd.mutate();
        int sz = AndroidUtilities.dp(22);
        m.setBounds((int) (cx - sz * 0.5f), (int) (cy - sz * 0.5f), (int) (cx + sz * 0.5f), (int) (cy + sz * 0.5f));
        m.setColorFilter(WHITE_ICON_FILTER);
        m.setAlpha(alpha);
        m.draw(c);
        return;
      }
    } catch (Throwable ignored) {}
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setColor(0xFFFFFFFF);
    p.setAlpha(alpha);
    p.setStyle(Paint.Style.FILL);
    float r = AndroidUtilities.dp(9);
    Path path = new Path();
    path.moveTo(cx - r * 0.78f, cy - r * 0.78f);
    path.lineTo(cx + r * 0.92f, cy);
    path.lineTo(cx - r * 0.78f, cy + r * 0.78f);
    path.lineTo(cx - r * 0.42f, cy + r * 0.14f);
    path.lineTo(cx + r * 0.25f, cy);
    path.lineTo(cx - r * 0.42f, cy - r * 0.14f);
    path.close();
    c.drawPath(path, p);
  }

  private static void drawMicFallback(Canvas c, float cx, float cy, int alpha) {
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setColor(0xFFFFFFFF);
    p.setAlpha(alpha);
    p.setStyle(Paint.Style.FILL);
    float r = AndroidUtilities.dpf2(8.5f);
    c.drawRoundRect(new RectF(cx - r * 0.34f, cy - r * 0.85f, cx + r * 0.34f, cy + r * 0.22f), r * 0.34f, r * 0.34f, p);
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(AndroidUtilities.dpf2(1.8f));
    p.setStrokeCap(Paint.Cap.ROUND);
    c.drawArc(new RectF(cx - r * 0.62f, cy - r * 0.38f, cx + r * 0.62f, cy + r * 0.52f), 0f, 180f, false, p);
    c.drawLine(cx, cy + r * 0.52f, cx, cy + r * 0.88f, p);
    c.drawLine(cx - r * 0.36f, cy + r * 0.88f, cx + r * 0.36f, cy + r * 0.88f, p);
  }

  /**
   * Renders a borderless Gemini Live style circular aurora orb: deep obsidian void
   * seamlessly dissolving into velvety cobalt, radiant sky-cyan, and indigo-blue smoke waves
   * that flow uniquely on each button and glide in real time with phone tilt and voice level.
   */
  private static void drawGeminiTiltOrb(
      Canvas c, float cx, float cy, float orbR, int alpha, float pressAnim, float btnSeed,
      Paint fillP, Paint auroraP, Paint cyanP, Paint indigoP, Paint pressP) {
    if (orbR <= 1f || alpha <= 1) return;

    long now = SystemClock.uptimeMillis();
    stepTiltSmoothing(now);

    float speedMul = 0.84f + 0.34f * (float) (0.5 + 0.5 * Math.sin(btnSeed * 1.93f));
    float swirlDir = (Math.sin(btnSeed * 3.17f) >= 0.0) ? 1.0f : -1.0f;
    float angleBias = (float) Math.sin(btnSeed * 2.41f) * 0.48f;
    float sec = (now * 0.001f) * speedMul;

    float t1 = sec * 1.48f * swirlDir + btnSeed * 1.73f;
    float t2 = sec * 0.94f * (-swirlDir) + btnSeed * 2.89f;
    float t3 = sec * 2.02f + btnSeed * 1.19f;
    float breath = (float) Math.sin(t3);
    float voiceBoost = (now - lastMicMs < 380L) ? Math.min(1f, micLevel * 1.2f) : 0f;

    float waveX = (float) (Math.sin(t1) * 0.28 + Math.cos(t2) * 0.16);
    float waveY = (float) (Math.cos(t1) * 0.20 + Math.sin(t2) * 0.14);
    float dirX = smoothTiltX * 0.96f + waveX;
    float dirY = smoothTiltY * 0.90f + 0.36f + waveY;

    float mag = (float) Math.hypot(dirX, dirY);
    float angle = ((mag > 0.001f) ? (float) Math.atan2(dirY, dirX) : 1.5707963f) + angleBias * 0.65f;
    float strength = Math.max(0.38f, Math.min(1.0f, mag * 0.85f));

    // 1. Deep obsidian void smoothly melting into rich Gemini sapphire/cobalt blue (immutable SkShader)
    float span = orbR * 1.08f;
    if (fillP.getShader() != GEMINI_BASE_SHADER) fillP.setShader(GEMINI_BASE_SHADER);
    fillP.setAlpha(alpha);
    int sc = c.save();
    c.translate(cx, cy);
    c.rotate(angle * 57.29578f);
    c.scale(span, span);
    c.drawCircle(0f, 0f, orbR / span, fillP);
    c.restoreToCount(sc);

    // 2. Primary fluid Gemini cobalt aurora cloud pooled along the tilted hemisphere
    float aurAngle = angle + (float) Math.sin(t1 * 0.7f) * 0.24f * swirlDir;
    float aurDist = orbR * (0.48f * strength);
    float aurRad = Math.max(1f, orbR * (1.16f + breath * 0.12f + voiceBoost * 0.22f + pressAnim * 0.15f));
    float aurDx = (float) Math.cos(aurAngle) * aurDist;
    float aurDy = (float) Math.sin(aurAngle) * aurDist;
    if (auroraP.getShader() != GEMINI_AURORA_SHADER) auroraP.setShader(GEMINI_AURORA_SHADER);
    auroraP.setAlpha(alpha);
    sc = c.save();
    c.translate(cx + aurDx, cy + aurDy);
    c.scale(aurRad, aurRad);
    c.drawCircle(-aurDx / aurRad, -aurDy / aurRad, orbR / aurRad, auroraP);
    c.restoreToCount(sc);

    // 3. Soft radiant sky-cyan Gemini smoke crest undulating along the glowing arc
    float crestAngle = angle + ((float) Math.sin(t2) * 0.68f + angleBias * 0.45f) * swirlDir + smoothTiltX * 0.24f;
    float crestDist = orbR * (0.62f + 0.10f * breath);
    float crestRad = Math.max(1f, orbR * (0.94f + breath * 0.12f + voiceBoost * 0.26f + pressAnim * 0.14f));
    float crestDx = (float) Math.cos(crestAngle) * crestDist;
    float crestDy = (float) Math.sin(crestAngle) * crestDist;
    if (cyanP.getShader() != GEMINI_CYAN_SHADER) cyanP.setShader(GEMINI_CYAN_SHADER);
    cyanP.setAlpha(alpha);
    sc = c.save();
    c.translate(cx + crestDx, cy + crestDy);
    c.scale(crestRad, crestRad);
    c.drawCircle(-crestDx / crestRad, -crestDy / crestRad, orbR / crestRad, cyanP);
    c.restoreToCount(sc);

    // 4. Counter-drifting indigo-blue smoke ripple for organic living Gemini Live depth
    float indAngle = angle + (-0.90f * swirlDir) + (float) Math.cos(t1) * 0.58f;
    float indDist = orbR * (0.58f - 0.07f * breath);
    float indRad = Math.max(1f, orbR * (0.88f - breath * 0.08f + voiceBoost * 0.18f));
    float indDx = (float) Math.cos(indAngle) * indDist;
    float indDy = (float) Math.sin(indAngle) * indDist;
    if (indigoP.getShader() != GEMINI_INDIGO_SHADER) indigoP.setShader(GEMINI_INDIGO_SHADER);
    indigoP.setAlpha(alpha);
    sc = c.save();
    c.translate(cx + indDx, cy + indDy);
    c.scale(indRad, indRad);
    c.drawCircle(-indDx / indRad, -indDy / indRad, orbR / indRad, indigoP);
    c.restoreToCount(sc);

    // 5. Silky tactile energy bloom on press (no harsh flash, no button contour)
    if (pressAnim > 0.01f) {
      float prRad = Math.max(1f, orbR * 1.15f);
      if (pressP.getShader() != GEMINI_PRESS_SHADER) pressP.setShader(GEMINI_PRESS_SHADER);
      pressP.setAlpha(Math.round(alpha * pressAnim));
      sc = c.save();
      c.translate(cx, cy);
      c.scale(prRad, prRad);
      c.drawCircle(0f, 0f, orbR / prRad, pressP);
      c.restoreToCount(sc);
    }
  }

  public static void acquireExternalTilt(Context ctx) {
    acquireTiltSensor(ctx);
  }

  public static void releaseExternalTilt() {
    releaseTiltSensor();
  }

  private static final int[] GEMINI_BG_BASE_COLORS = {
      0xFF010207, 0xFF020612, 0xFF050F2B, 0xFF091B4A, 0xFF0E296B
  };
  private static final int[] GEMINI_BG_AURORA_COLORS = {
      0xB012388A, 0x780B2461, 0x3506143A, 0x0001030A
  };
  private static final int[] GEMINI_BG_CREST_COLORS = {
      0x8C1E4ED8, 0x55123494, 0x22081A52, 0x0001040D
  };
  private static final int[] GEMINI_BG_INDIGO_COLORS = {
      0x781B2C7A, 0x420D1A52, 0x0001030A
  };
  private static final LinearGradient GEMINI_BG_BASE_SHADER = new LinearGradient(
      -1f, 0f, 1f, 0f, GEMINI_BG_BASE_COLORS, GEMINI_BASE_POS, Shader.TileMode.CLAMP);
  private static final RadialGradient GEMINI_BG_AURORA_SHADER = new RadialGradient(
      0f, 0f, 1f, GEMINI_BG_AURORA_COLORS, GEMINI_AURORA_POS, Shader.TileMode.CLAMP);
  private static final RadialGradient GEMINI_BG_CREST_SHADER = new RadialGradient(
      0f, 0f, 1f, GEMINI_BG_CREST_COLORS, GEMINI_CYAN_POS, Shader.TileMode.CLAMP);
  private static final RadialGradient GEMINI_BG_INDIGO_SHADER = new RadialGradient(
      0f, 0f, 1f, GEMINI_BG_INDIGO_COLORS, GEMINI_INDIGO_POS, Shader.TileMode.CLAMP);
  private static final Path sendClipPath = new Path();

  /**
   * Renders a deep dark-navy tilt-reactive Gemini smoke backdrop for full-screen overlays (zero allocation).
   */
  public static void drawGeminiBackdrop(Canvas c, int w, int h) {
    if (c == null || w <= 0 || h <= 0) return;
    long now = SystemClock.uptimeMillis();
    stepTiltSmoothing(now);

    float cx = w * 0.5f;
    float cy = h * 0.5f;
    float R = Math.max(w, h) * 0.62f;

    float sec = now * 0.001f;
    float t1 = sec * 0.72f;
    float t2 = sec * -0.48f + 1.9f;
    float t3 = sec * 1.05f + 0.7f;
    float breath = (float) Math.sin(t3);

    float waveX = (float) (Math.sin(t1) * 0.26 + Math.cos(t2) * 0.16);
    float waveY = (float) (Math.cos(t1) * 0.18 + Math.sin(t2) * 0.14);
    float dirX = smoothTiltX * 0.90f + waveX;
    float dirY = smoothTiltY * 0.85f + 0.42f + waveY;

    float mag = (float) Math.hypot(dirX, dirY);
    float angle = (mag > 0.001f) ? (float) Math.atan2(dirY, dirX) : 1.5707963f;
    float strength = Math.max(0.40f, Math.min(1.0f, mag * 0.85f));

    // 1. Deep obsidian void smoothly melting into dark midnight navy
    float span = Math.max(w, h) * 0.78f;
    orbShaderMat.setScale(span, span);
    orbShaderMat.postRotate(angle * 57.29578f);
    orbShaderMat.postTranslate(cx, cy);
    GEMINI_BG_BASE_SHADER.setLocalMatrix(orbShaderMat);
    rcFillP.setShader(GEMINI_BG_BASE_SHADER);
    rcFillP.setAlpha(255);
    c.drawRect(0, 0, w, h, rcFillP);

    // 2. Deep sapphire aurora smoke plume
    float aurAngle = angle + (float) Math.sin(t1 * 0.7f) * 0.24f;
    float aurDist = R * (0.45f * strength);
    float aurRad = Math.max(1f, R * (1.18f + breath * 0.12f));
    orbShaderMat.setScale(aurRad, aurRad);
    orbShaderMat.postTranslate(cx + (float) Math.cos(aurAngle) * aurDist, cy + (float) Math.sin(aurAngle) * aurDist);
    GEMINI_BG_AURORA_SHADER.setLocalMatrix(orbShaderMat);
    rcAuroraP.setShader(GEMINI_BG_AURORA_SHADER);
    rcAuroraP.setAlpha(220);
    c.drawRect(0, 0, w, h, rcAuroraP);

    // 3. Subtle dark royal-cobalt Gemini smoke crest
    float crestAngle = angle + (float) Math.sin(t2) * 0.62f + smoothTiltX * 0.25f;
    float crestDist = R * (0.60f + 0.08f * breath);
    float crestRad = Math.max(1f, R * (0.98f + breath * 0.12f));
    orbShaderMat.setScale(crestRad, crestRad);
    orbShaderMat.postTranslate(cx + (float) Math.cos(crestAngle) * crestDist, cy + (float) Math.sin(crestAngle) * crestDist);
    GEMINI_BG_CREST_SHADER.setLocalMatrix(orbShaderMat);
    rcCyanP.setShader(GEMINI_BG_CREST_SHADER);
    rcCyanP.setAlpha(185);
    c.drawRect(0, 0, w, h, rcCyanP);

    // 4. Deep midnight-indigo counter-drifting ripple
    float indAngle = angle - 0.88f + (float) Math.cos(t1) * 0.55f;
    float indDist = R * (0.55f - 0.07f * breath);
    float indRad = Math.max(1f, R * (0.92f - breath * 0.08f));
    orbShaderMat.setScale(indRad, indRad);
    orbShaderMat.postTranslate(cx + (float) Math.cos(indAngle) * indDist, cy + (float) Math.sin(indAngle) * indDist);
    GEMINI_BG_INDIGO_SHADER.setLocalMatrix(orbShaderMat);
    rcIndigoP.setShader(GEMINI_BG_INDIGO_SHADER);
    rcIndigoP.setAlpha(190);
    c.drawRect(0, 0, w, h, rcIndigoP);
  }

  /**
   * Called directly from ChatActivityEnterView.SendButton.onDraw to render the exact same
   * animated Gemini Live tilt-reactive smoke orb natively inside the Send button's backgroundRect.
   */
  public static void drawSendButtonOrb(Canvas c, RectF rect, float radius, View hostView) {
    if (c == null || rect == null || rect.width() <= 1f || rect.height() <= 1f) return;
    float sVis = 0f;
    if (hostView != null && hostView.getVisibility() == View.VISIBLE) {
      sVis = hostView.getAlpha() * Math.min(hostView.getScaleX(), hostView.getScaleY());
    }
    lastSendButtonVis = sVis;
    lastSendButtonDrawMs = SystemClock.uptimeMillis();
    if (sVis < 0.99f) {
      InputGlowOverlay ov = activeInputOverlay.get();
      if (ov != null && ov.isAttachedToWindow()) {
        ov.triggerTransitionBoost(280L);
      }
    }
    float cx = rect.centerX();
    float cy = rect.centerY();
    float orbR = Math.max(rect.width(), rect.height()) * 0.54f;
    float pressAnim = (hostView != null && hostView.isPressed()) ? 0.85f : 0f;

    sendClipPath.reset();
    sendClipPath.addRoundRect(rect, radius, radius, Path.Direction.CW);
    int sc = c.save();
    c.clipPath(sendClipPath);
    drawGeminiTiltOrb(c, cx, cy, orbR, 255, pressAnim, 7.13f,
        rcFillP, rcAuroraP, rcCyanP, rcIndigoP, rcPressP);
    c.restoreToCount(sc);

    if (hostView != null && hostView.isAttachedToWindow() && hostView.getVisibility() == View.VISIBLE && hostView.getAlpha() > 0.01f) {
      activeSendView = new WeakReference<>(hostView);
      if (sVis < 0.99f) {
        hostView.postInvalidateOnAnimation();
      } else if (!chatListScrolling) {
        hostView.postInvalidateDelayed(40L);
      }
    }
  }

  private static final Set<View> directOrbViews = Collections.newSetFromMap(new WeakHashMap<>());

  /**
   * Called directly from ChatActivityEnterView's botButton.onDraw so the classic gray slash
   * icon can NEVER appear even for a single millisecond on chat entry or button transitions.
   */
  public static boolean drawBotButtonDirect(Canvas c, ImageView iv) {
    if (c == null || iv == null) return false;
    directOrbViews.add(iv);
    int w = iv.getWidth(), h = iv.getHeight();
    if (w <= 0 || h <= 0) return true;
    Drawable icon = extractIconDrawable(iv.getDrawable());
    float cx = w * 0.5f;
    float cy = h * 0.5f;
    float pressAnim = iv.isPressed() ? 0.85f : 0f;
    float orbR = Math.min(AndroidUtilities.dpf2(18.0f), Math.min(w, h) * 0.5f - AndroidUtilities.dpf2(3.0f)) * (1f - 0.055f * pressAnim);
    if (orbR > AndroidUtilities.dpf2(1.5f)) {
      drawGeminiTiltOrb(c, cx, cy, orbR, 255, pressAnim, 4.73f,
          rcFillP, rcAuroraP, rcCyanP, rcIndigoP, rcPressP);
      if (icon != null) {
        drawSingleIconWhite(c, icon, cx, cy, 1f - 0.04f * pressAnim, orbR * 1.60f, 255);
      }
    }
    if (iv.isAttachedToWindow() && iv.getVisibility() == View.VISIBLE && iv.getAlpha() > 0.01f) {
      if (iv.getScaleX() < 0.99f || iv.getAlpha() < 0.99f || iv.isPressed()) {
        iv.postInvalidateOnAnimation();
      } else if (!chatListScrolling) {
        iv.postInvalidateDelayed(40L);
      }
    }
    return true;
  }

  private static void drawWhiteDrawableInPlace(Canvas c, Drawable d, int alpha) {
    if (d == null || alpha <= 1) return;
    ColorFilter prevCf = (Build.VERSION.SDK_INT >= 21) ? d.getColorFilter() : null;
    int prevA = d.getAlpha();
    d.setColorFilter(WHITE_ICON_FILTER);
    d.setAlpha(alpha);
    d.draw(c);
    d.setAlpha(prevA);
    d.setColorFilter(prevCf);
  }

  public static void drawRecordOrbOnCanvas(Canvas c, float rcAlpha, float cx, float cy, float rad, float sendProg, float seekProg, boolean isVid, Drawable micD, Drawable camD, Drawable sndD) {
    if (c == null || rcAlpha < 0.04f || rad <= AndroidUtilities.dp(3) || seekProg >= 0.25f) return;
    if (rad > AndroidUtilities.dp(20)) {
      lastRecordCircleDrawMs = SystemClock.uptimeMillis();
    }
    int alpha = Math.round(255f * rcAlpha * Math.max(0f, 1f - seekProg * 4f));
    drawGeminiTiltOrb(c, cx, cy, rad, alpha, 0f, 5.27f, rcFillP, rcAuroraP, rcCyanP, rcIndigoP, rcPressP);
    Drawable activeMode = isVid ? (camD != null ? camD : micD) : micD;
    if (sendProg < 0.99f) {
      drawWhiteDrawableInPlace(c, activeMode, Math.round(alpha * (1f - sendProg)));
    }
    if (sendProg > 0.01f) {
      drawWhiteDrawableInPlace(c, sndD, Math.round(alpha * sendProg));
    }
  }

  private static class InputGlowOverlay extends View {
    private final ViewGroup enterView;
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbAuroraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbCyanPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbIndigoPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbPressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix mat = new Matrix();
    private final int[] myLoc = new int[2], btnLoc = new int[2];
    private final float[] posTmp = new float[2];
    private final List<View> tmpViews = new ArrayList<>(64);
    private final WeakHashMap<View, Float> pressMap = new WeakHashMap<>();
    private final WeakHashMap<View, Float> btnSeedMap = new WeakHashMap<>();
    private float nextBtnSeed = 1.17f;
    private SweepGradient grad;
    private float lastCx = -1, lastCy = -1;
    private EditText cachedEt;
    private EditText watchedEt;
    private boolean lastEtEmpty = true;
    private long transitionBoostUntilMs = 0L;
    private View cachedBox;
    private View cachedRecordPanel;
    private View cachedRecordedAudioPanel;
    private long lastRecordPanelResolveMs = 0L;
    private long lastViewScanMs = 0L;
    private int lastTreeCount = -1;
    private boolean sensorAcquired = false;

    private final TextWatcher etWatcher = new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
      @Override public void afterTextChanged(Editable s) {
        boolean nowEmpty = (s == null || s.length() == 0);
        if (nowEmpty != lastEtEmpty) {
          lastEtEmpty = nowEmpty;
          triggerTransitionBoost(380L);
        }
      }
    };

    InputGlowOverlay(Context ctx, ViewGroup enterView) {
      super(ctx);
      this.enterView = enterView;
      rimPaint.setStyle(Paint.Style.STROKE);
      rimPaint.setStrokeWidth(AndroidUtilities.dpf2(2.3f));
      orbFillPaint.setStyle(Paint.Style.FILL);
      orbAuroraPaint.setStyle(Paint.Style.FILL);
      orbCyanPaint.setStyle(Paint.Style.FILL);
      orbIndigoPaint.setStyle(Paint.Style.FILL);
      orbPressPaint.setStyle(Paint.Style.FILL);
    }

    void triggerTransitionBoost(long durationMs) {
      long until = SystemClock.uptimeMillis() + durationMs;
      if (until > transitionBoostUntilMs) transitionBoostUntilMs = until;
      invalidate();
    }

    void markViewsDirtyAndBoost(long durationMs) {
      lastTreeCount = -1;
      lastViewScanMs = 0L;
      triggerTransitionBoost(durationMs);
    }

    private void updateSensorBinding(boolean active) {
      if (active && !sensorAcquired) {
        sensorAcquired = true;
        acquireTiltSensor(getContext());
      } else if (!active && sensorAcquired) {
        sensorAcquired = false;
        releaseTiltSensor();
      }
    }

    @Override
    protected void onAttachedToWindow() {
      super.onAttachedToWindow();
      chatListScrolling = false;
      activeInputOverlay = new WeakReference<>(this);
      updateSensorBinding(getWindowVisibility() == VISIBLE);
      markViewsDirtyAndBoost(850L);
    }

    @Override
    protected void onDetachedFromWindow() {
      chatListScrolling = false;
      if (watchedEt != null) {
        try { watchedEt.removeTextChangedListener(etWatcher); } catch (Throwable ignored) {}
        watchedEt = null;
      }
      if (activeInputOverlay.get() == this) {
        activeInputOverlay = new WeakReference<>(null);
      }
      updateSensorBinding(false);
      super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
      super.onWindowVisibilityChanged(visibility);
      updateSensorBinding(visibility == VISIBLE && isAttachedToWindow());
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
      int wm = MeasureSpec.getMode(widthMeasureSpec), ws = MeasureSpec.getSize(widthMeasureSpec);
      int hm = MeasureSpec.getMode(heightMeasureSpec), hs = MeasureSpec.getSize(heightMeasureSpec);
      int w = (wm == MeasureSpec.EXACTLY) ? ws : 0;
      int h = (hm == MeasureSpec.EXACTLY) ? hs : 0;
      if ((w == 0 || h == 0) && enterView != null) {
        int maxW = 0, maxH = 0;
        for (int i = 0; i < enterView.getChildCount(); i++) {
          View ch = enterView.getChildAt(i);
          if (ch == this || ch.getVisibility() == GONE) continue;
          int cw = ch.getMeasuredWidth();
          int chH = ch.getMeasuredHeight();
          ViewGroup.LayoutParams lp = ch.getLayoutParams();
          if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            cw += mlp.leftMargin + mlp.rightMargin;
            chH += mlp.topMargin + mlp.bottomMargin;
          }
          if (cw > maxW) maxW = cw;
          if (chH > maxH) maxH = chH;
        }
        if (w == 0) w = (wm == MeasureSpec.AT_MOST) ? Math.min(maxW, ws) : maxW;
        if (h == 0) h = (hm == MeasureSpec.AT_MOST) ? Math.min(maxH, hs) : maxH;
      }
      setMeasuredDimension(w, h);
    }

    private void getPosRelativeToSelf(View v, float[] out) {
      float x = 0f, y = 0f;
      View cur = v;
      while (cur != null && cur != enterView) {
        x += cur.getLeft() + cur.getTranslationX();
        y += cur.getTop() + cur.getTranslationY();
        ViewParent p = cur.getParent();
        if (p instanceof View) {
          View pv = (View) p;
          x -= pv.getScrollX();
          y -= pv.getScrollY();
          cur = pv;
        } else {
          cur = null;
        }
      }
      if (cur == enterView) {
        out[0] = x - getLeft() - getTranslationX();
        out[1] = y - getTop() - getTranslationY();
      } else {
        getLocationInWindow(myLoc);
        v.getLocationInWindow(btnLoc);
        out[0] = btnLoc[0] - myLoc[0];
        out[1] = btnLoc[1] - myLoc[1];
      }
    }

    private void resolveTarget(long now) {
      if (cachedEt != null && cachedEt.isAttachedToWindow() && cachedBox != null && cachedBox.isAttachedToWindow()) return;
      cachedEt = null;
      cachedBox = null;
      tmpViews.clear();
      collectViews(enterView, tmpViews);
      lastViewScanMs = now;
      lastTreeCount = tmpViews.size();
      for (int i = 0; i < tmpViews.size(); i++) {
        View v = tmpViews.get(i);
        if (v instanceof EditText && v.getVisibility() == View.VISIBLE) {
          cachedEt = (EditText) v;
          break;
        }
      }
      if (cachedEt == null) return;
      View cur = cachedEt;
      View best = cachedEt;
      int ew = enterView.getWidth();
      for (int k = 0; k < 5 && cur.getParent() instanceof View; k++) {
        View p = (View) cur.getParent();
        if (p == enterView) break;
        int pw = p.getWidth(), ph = p.getHeight();
        if (pw > AndroidUtilities.dp(100) && ph >= AndroidUtilities.dp(36) && ph <= AndroidUtilities.dp(170) && (ew <= 0 || pw <= ew)) {
          best = p;
        }
        cur = p;
      }
      cachedBox = best;
      if (watchedEt != cachedEt) {
        if (watchedEt != null) {
          try { watchedEt.removeTextChangedListener(etWatcher); } catch (Throwable ignored) {}
        }
        watchedEt = cachedEt;
        lastEtEmpty = (watchedEt.getText() == null || watchedEt.getText().length() == 0);
        try { watchedEt.addTextChangedListener(etWatcher); } catch (Throwable ignored) {}
      }
    }

    private void resolveRecordPanels(long now) {
      if (enterView == null) return;
      if (cachedRecordPanel != null && cachedRecordedAudioPanel != null) return;
      if (lastRecordPanelResolveMs != 0L && now - lastRecordPanelResolveMs < 2000L) return;
      lastRecordPanelResolveMs = now;
      if (enterView instanceof ChatActivityEnterView) {
        try {
          View rap = ((ChatActivityEnterView) enterView).recordedAudioPanel;
          if (rap != null) cachedRecordedAudioPanel = rap;
        } catch (Throwable ignored) {}
      }
      Class<?> cls = enterView.getClass();
      while (cls != null && cls != Object.class) {
        if (cachedRecordPanel == null) {
          try {
            java.lang.reflect.Field f = cls.getDeclaredField("recordPanel");
            f.setAccessible(true);
            Object val = f.get(enterView);
            if (val instanceof View) cachedRecordPanel = (View) val;
          } catch (Throwable ignored) {}
        }
        if (cachedRecordedAudioPanel == null) {
          try {
            java.lang.reflect.Field f = cls.getDeclaredField("recordedAudioPanel");
            f.setAccessible(true);
            Object val = f.get(enterView);
            if (val instanceof View) cachedRecordedAudioPanel = (View) val;
          } catch (Throwable ignored) {}
        }
        if (cachedRecordPanel != null && cachedRecordedAudioPanel != null) break;
        cls = cls.getSuperclass();
      }
    }

    private boolean isInsideRecordPanel(View v) {
      if (v == null) return false;
      if (cachedRecordPanel != null && isDescendantOf(v, cachedRecordPanel)) return true;
      if (cachedRecordedAudioPanel != null && isDescendantOf(v, cachedRecordedAudioPanel)) return true;
      return false;
    }

    private boolean isInsideSendButton(View v) {
      View cur = v;
      while (cur != null && cur != enterView) {
        if (cur instanceof ChatActivityEnterView.SendButton) return true;
        ViewParent p = cur.getParent();
        cur = (p instanceof View) ? (View) p : null;
      }
      return false;
    }

    private float getButtonSeed(View v) {
      if (v == null) return 2.31f;
      Float s = btnSeedMap.get(v);
      if (s == null) {
        s = nextBtnSeed;
        nextBtnSeed += 2.618034f;
        btnSeedMap.put(v, s);
      }
      return s;
    }

    private float updatePressAnim(View v) {
      Float prev = pressMap.get(v);
      float p = (prev != null) ? prev : 0f;
      if (v != null && v.isPressed()) {
        p = Math.min(1f, p + 0.42f);
      } else {
        p = Math.max(0f, p - 0.22f);
      }
      if (v != null) pressMap.put(v, p);
      return p;
    }

    private float getMaxSendButtonVis(List<View> all) {
      float maxV = 0f;
      for (int i = 0; i < all.size(); i++) {
        View v = all.get(i);
        if (v instanceof ChatActivityEnterView.SendButton && v.getParent() != null) {
          float vis = getEffectiveAlpha(v, enterView) * getEffectiveScale(v, enterView);
          if (vis > maxV) maxV = vis;
        }
      }
      return maxV;
    }

    private View findRightActionButton(List<View> all, float boxRight, float boxBottom, float boxH) {
      float zoneLeft = boxRight - Math.max(boxH, AndroidUtilities.dp(52)) - AndroidUtilities.dp(6);
      float zoneTop = boxBottom - Math.max(boxH, AndroidUtilities.dp(54)) - AndroidUtilities.dp(6);
      View best = null;
      float bestRight = -1f;
      for (int i = 0; i < all.size(); i++) {
        View v = all.get(i);
        if (v == this || v == enterView || v == cachedBox || v.getParent() == null) continue;
        if (isInsideRecordPanel(v)) continue;
        if (isInsideSendButton(v)) continue;
        if (!isEffectivelyVisible(v, enterView)) continue;
        int vw = v.getWidth(), vh = v.getHeight();
        if (vw < AndroidUtilities.dp(30) || vh < AndroidUtilities.dp(30) || vw > AndroidUtilities.dp(64) || vh > AndroidUtilities.dp(64)) continue;
        if (Math.abs(vw - vh) > AndroidUtilities.dp(12)) continue;
        getPosRelativeToSelf(v, posTmp);
        float vx = posTmp[0];
        float vy = posTmp[1];
        float vCx = vx + vw * 0.5f;
        float vCy = vy + vh * 0.5f;
        if (vCx >= zoneLeft && vx + vw <= boxRight + AndroidUtilities.dp(10) && vCy >= zoneTop && vCy <= boxBottom + AndroidUtilities.dp(6)) {
          if (vx + vw > bestRight || (best != null && vx + vw == bestRight && vw < best.getWidth())) {
            bestRight = vx + vw;
            best = v;
          }
        }
      }
      return best;
    }

    @Override
    protected void onDraw(Canvas c) {
      if (!isAttachedToWindow()) return;
      long now = SystemClock.uptimeMillis();
      resolveTarget(now);
      if (cachedEt == null || cachedBox == null || !cachedEt.isShown() || !cachedBox.isShown()) {
        postInvalidateDelayed(350L);
        return;
      }
      int bw = cachedBox.getWidth(), bh = cachedBox.getHeight();
      if (bw < AndroidUtilities.dp(80) || bh < AndroidUtilities.dp(30) || bh > AndroidUtilities.dp(180)) {
        postInvalidateDelayed(250L);
        return;
      }
      getPosRelativeToSelf(cachedBox, posTmp);
      float x = posTmp[0];
      float y = posTmp[1];
      if (y < -AndroidUtilities.dp(10) || y > getHeight()) {
        postInvalidateDelayed(250L);
        return;
      }

      stepTiltSmoothing(now);
      resolveRecordPanels(now);

      float ins = AndroidUtilities.dpf2(1.0f);
      rf.set(x + ins, y + ins, x + bw - ins, y + bh - ins);
      float rad = (bh <= AndroidUtilities.dp(56)) ? (rf.height() * 0.5f) : Math.min(AndroidUtilities.dpf2(23f), rf.height() * 0.5f);
      float cx = rf.centerX(), cy = rf.centerY();

      if (grad == null || Math.abs(cx - lastCx) > 4f || Math.abs(cy - lastCy) > 4f) {
        lastCx = cx; lastCy = cy;
        grad = new SweepGradient(cx, cy, DEEP_BLUE_COLORS, null);
      }

      boolean focused = cachedEt.hasFocus() || (cachedEt.getText() != null && cachedEt.getText().length() > 0);
      boolean dark = Theme.isCurrentThemeDark();
      float deg = ((now % 4800L) / 4800f) * 360f + smoothTiltX * 42f - smoothTiltY * 26f;
      mat.setRotate(deg, cx, cy);
      grad.setLocalMatrix(mat);

      rimPaint.setShader(grad);
      rimPaint.setAlpha(focused ? (dark ? 230 : 210) : (dark ? 140 : 105));
      c.drawRoundRect(rf, rad, rad, rimPaint);

      boolean rcDrawing = (now - lastRecordCircleDrawMs) < 35L;

      int curTreeCount = countViewTree(enterView);
      if (tmpViews.isEmpty() || curTreeCount != lastTreeCount || (now - lastViewScanMs) >= 200L) {
        tmpViews.clear();
        collectViews(enterView, tmpViews);
        lastViewScanMs = now;
        lastTreeCount = tmpViews.size();
      }

      View rightBtn = null;
      float mainOrbCx = (bh <= AndroidUtilities.dp(56)) ? (rf.right - rf.height() * 0.5f) : (rf.right - AndroidUtilities.dp(22));
      float mainOrbCy = (bh <= AndroidUtilities.dp(56)) ? rf.centerY() : (rf.bottom - AndroidUtilities.dp(22));
      float mainBaseR = (bh <= AndroidUtilities.dp(56)) ? (rf.height() * 0.5f - AndroidUtilities.dpf2(1.8f)) : AndroidUtilities.dp(20);

      float sendVis = getMaxSendButtonVis(tmpViews);
      boolean anyTransition = (now < transitionBoostUntilMs) || (sendVis > 0.01f && sendVis < 0.99f);

      // 1. Primary right button (voice / video); SendButton & edit doneButton render their Gemini orb natively inside SendButton.onDraw
      boolean sendBtnDominant = (sendVis >= 0.42f) || ((now - lastSendButtonDrawMs) < 50L && lastSendButtonVis >= 0.42f);
      if (!rcDrawing && !sendBtnDominant) {
        rightBtn = findRightActionButton(tmpViews, x + bw, y + bh, bh);
        if (rightBtn != null) {
          float btnScale = getEffectiveScale(rightBtn, enterView);
          float btnAlpha = getEffectiveAlpha(rightBtn, enterView);
          float pAnim = updatePressAnim(rightBtn);
          if ((btnScale > 0.01f && btnScale < 0.99f) || (btnAlpha > 0.01f && btnAlpha < 0.99f) || pAnim > 0.01f) {
            anyTransition = true;
          }
          float orbR = mainBaseR * btnScale * (1f - 0.055f * pAnim);

          if (orbR > AndroidUtilities.dpf2(1.5f) && btnAlpha > 0.008f) {
            int aInt = Math.round(255f * btnAlpha);
            drawGeminiTiltOrb(c, mainOrbCx, mainOrbCy, orbR, aInt, pAnim, 6.41f,
                orbFillPaint, orbAuroraPaint, orbCyanPaint, orbIndigoPaint, orbPressPaint);

            if (!drawCenteredIcons(c, rightBtn, enterView, mainOrbCx, mainOrbCy, btnAlpha, orbR)) {
              drawMicFallback(c, mainOrbCx, mainOrbCy, aInt);
            }
          }
        }
      }

      // 2. Secondary chat input bar buttons (emoji/keyboard, attach/files, notify bell, schedule, gift, etc.)
      // Rendered immediately on frame 0 without micBusy delay so classic icons never flash on record release/cancel or text clear.
      if (getEffectiveAlpha(cachedEt, enterView) > 0.01f) {
        float rowTop = rf.bottom - AndroidUtilities.dp(50);
        float rowBot = rf.bottom + AndroidUtilities.dp(3);
        float minBtnSz = AndroidUtilities.dp(30);
        float maxBtnSz = AndroidUtilities.dp(58);
        float maxDiff = AndroidUtilities.dp(12);
        float minDistFromMain = AndroidUtilities.dp(24);
        float secCapR = Math.min(AndroidUtilities.dpf2(18.0f), Math.max(AndroidUtilities.dp(13), mainBaseR - AndroidUtilities.dpf2(1.2f)));

        for (int i = 0; i < tmpViews.size(); i++) {
          View v = tmpViews.get(i);
          if (!(v instanceof ImageView)) continue;
          if (v == this || v == enterView || v == cachedBox || v == rightBtn || v.getParent() == null) continue;
          if (rightBtn != null && isDescendantOf(v, rightBtn)) continue;
          if (isInsideRecordPanel(v) || isInsideSendButton(v) || directOrbViews.contains(v)) continue;
          if (!v.isClickable() && !v.hasOnClickListeners()) continue;

          float effAlpha = getEffectiveAlpha(v, enterView);
          float effScale = getEffectiveScale(v, enterView);
          if (effAlpha < 0.01f || effScale < 0.02f) continue;

          int vw = v.getWidth(), vh = v.getHeight();
          if (vw < minBtnSz || vh < minBtnSz || vw > maxBtnSz || vh > maxBtnSz) continue;
          if (Math.abs(vw - vh) > maxDiff) continue;

          ImageView iv = (ImageView) v;
          Drawable icon = null;
          if (iv instanceof ChatActivityEnterViewAnimatedIconView) {
            try {
              if (((ChatActivityEnterViewAnimatedIconView) iv).isFormatMode()) {
                icon = iv.getContext().getResources().getDrawable(R.drawable.msg_edit);
              }
            } catch (Throwable ignored) {}
          }
          if (icon == null) icon = extractIconDrawable(iv.getDrawable());
          if (icon == null) continue;

          getPosRelativeToSelf(v, posTmp);
          float vx = posTmp[0];
          float vy = posTmp[1];
          float vCx = vx + vw * 0.5f;
          float vCy = vy + vh * 0.5f;

          if (vCx < rf.left - AndroidUtilities.dp(2) || vCx > rf.right + AndroidUtilities.dp(2)) continue;
          if (vCy < rowTop || vCy > rowBot) continue;
          if (mainOrbCx > -500f && Math.hypot(vCx - mainOrbCx, vCy - mainOrbCy) < minDistFromMain) continue;

          float btnCy = (bh <= AndroidUtilities.dp(56) && Math.abs(vCy - rf.centerY()) < AndroidUtilities.dp(5))
              ? rf.centerY() : vCy;
          float pAnim = updatePressAnim(v);
          if ((effScale > 0.01f && effScale < 0.99f) || (effAlpha > 0.01f && effAlpha < 0.99f) || pAnim > 0.01f) {
            anyTransition = true;
          }
          float baseR = Math.min(secCapR, Math.min(vw, vh) * 0.5f - AndroidUtilities.dpf2(3.0f));
          float orbR = baseR * effScale * (1f - 0.055f * pAnim);
          if (orbR <= AndroidUtilities.dpf2(1.5f)) continue;

          int aInt = Math.round(255f * effAlpha);
          drawGeminiTiltOrb(c, vCx, btnCy, orbR, aInt, pAnim, getButtonSeed(v),
              orbFillPaint, orbAuroraPaint, orbCyanPaint, orbIndigoPaint, orbPressPaint);

          drawSingleIconWhite(c, icon, vCx, btnCy, effScale * (1f - 0.04f * pAnim), orbR * 1.60f, aInt);
        }
      }

      if (anyTransition) {
        postInvalidateOnAnimation();
      } else if (!chatListScrolling) {
        postInvalidateDelayed(40L);
      }
    }
  }

  // ===== 3. CRISP DARK-BLUE PERIMETER LINE (RELIABLE REAL NOTIFICATIONS) =====

  private static boolean checkAccountSwitchSuppressed() {
    long now = SystemClock.uptimeMillis();
    int cur = UserConfig.selectedAccount;
    if (lastTrackedAcc < 0) {
      lastTrackedAcc = cur;
      return false;
    }
    if (lastTrackedAcc != cur) {
      lastTrackedAcc = cur;
      suppressGlowUntilMs = now + 1800L;
      return true;
    }
    return now < suppressGlowUntilMs;
  }

  public static ViewGroup getLiveDecorRoot() {
    try {
      LaunchActivity la = LaunchActivity.instance;
      if (la != null && !la.isFinishing() && la.getWindow() != null) {
        View d = la.getWindow().getDecorView();
        if (d instanceof ViewGroup && d.isAttachedToWindow()) {
          DrgPluginManager.currentRootView = d;
          return (ViewGroup) d;
        }
      }
    } catch (Throwable ignored) {}
    try {
      BaseFragment f = LaunchActivity.getLastFragment();
      if (f != null && f.getParentActivity() != null && f.getParentActivity().getWindow() != null) {
        View d = f.getParentActivity().getWindow().getDecorView();
        if (d instanceof ViewGroup && d.isAttachedToWindow()) {
          DrgPluginManager.currentRootView = d;
          return (ViewGroup) d;
        }
      }
    } catch (Throwable ignored) {}
    View cur = DrgPluginManager.currentRootView;
    if (cur instanceof ViewGroup && cur.isAttachedToWindow()) {
      return (ViewGroup) cur;
    }
    return null;
  }

  private static EdgeLineView obtainEdgeView() {
    ViewGroup vg = getLiveDecorRoot();
    if (vg == null) return null;
    View existing = vg.findViewWithTag("drg_edge_glow");
    EdgeLineView gv;
    if (existing instanceof EdgeLineView) {
      gv = (EdgeLineView) existing;
    } else {
      if (existing != null) vg.removeView(existing);
      gv = new EdgeLineView(vg.getContext());
      gv.setTag("drg_edge_glow");
      gv.setClickable(false);
      gv.setFocusable(false);
      if (Build.VERSION.SDK_INT >= 21) {
        gv.setElevation(AndroidUtilities.dp(50));
        gv.setTranslationZ(AndroidUtilities.dp(50));
      }
      vg.addView(gv, new FrameLayout.LayoutParams(-1, -1));
    }
    gv.bringToFront();
    activeEdgeView = new WeakReference<>(gv);
    return gv;
  }

  private static boolean markMsgSeen(int a, int mid) {
    long now = SystemClock.uptimeMillis();
    if (mid <= 0) {
      if (now - lastMsgGlowMs < 450L) return false;
      lastMsgGlowMs = now;
      return true;
    }
    String key = a + "_" + mid;
    synchronized (seenMsgKeys) {
      if (seenMsgKeys.contains(key)) return false;
      if (seenMsgKeys.size() > 96) {
        Iterator<String> it = seenMsgKeys.iterator();
        if (it.hasNext()) { it.next(); it.remove(); }
      }
      seenMsgKeys.add(key);
    }
    lastMsgGlowMs = now;
    return true;
  }

  // Kept as safe no-ops for backwards compatibility; edge glow triggers from NotificationsController hooks.
  public static void onUpdates(int a, ArrayList<TLRPC.Update> ups) {}
  public static void onInterfaceMessages(int a, ArrayList<MessageObject> msgs) {}
  public static void onNotification(int a) {}

  /**
   * Called immediately from NotificationsController.processNewMessages when Telegram
   * confirms an incoming message has notifications enabled (value == true, not muted).
   * Fires instantly without waiting for showOrUpdateNotification or being blocked by smart throttle.
   */
  public static void onIncomingNotification(int a, long dialogId, long topicId, MessageObject mo) {
    if (checkAccountSwitchSuppressed()) return;
    if (a != UserConfig.selectedAccount && !DrgPluginManager.isAccountEffectivelyActive(a)) return;
    try {
      if (mo == null || mo.isOut() || mo.isSending()) return;
      if (mo.messageOwner != null && (mo.messageOwner.silent || mo.messageOwner instanceof TLRPC.TL_messageService)) return;
      if (dialogId != 0 && MessagesController.getInstance(a).isDialogMuted(dialogId, topicId)) return;
      if (!markMsgSeen(a, mo.getId())) return;
      triggerEdgeGlow(0);
    } catch (Throwable ignored) {}
  }

  /**
   * Called from NotificationsController.showOrUpdateNotification as a secondary net
   * (e.g. FCM pushes) when notifications are not disabled and the message is not silent.
   */
  public static void onAudibleNotification(int a, long dialogId, long topicId, MessageObject mo) {
    if (checkAccountSwitchSuppressed()) return;
    if (a != UserConfig.selectedAccount && !DrgPluginManager.isAccountEffectivelyActive(a)) return;
    try {
      if (mo != null) {
        if (mo.isOut() || mo.isSending()) return;
        if (mo.messageOwner != null && (mo.messageOwner.silent || mo.messageOwner instanceof TLRPC.TL_messageService)) return;
      }
      if (dialogId != 0 && MessagesController.getInstance(a).isDialogMuted(dialogId, topicId)) return;
      int mid = (mo != null) ? mo.getId() : 0;
      if (!markMsgSeen(a, mid)) return;
      triggerEdgeGlow(0);
    } catch (Throwable ignored) {}
  }

  /**
   * Called from NotificationsController.processNewMessages when a message arrives
   * inside the currently opened chat. Fires for unmuted, non-silent messages even if in-chat sound is muted.
   */
  public static void onInChatNotification(int a, long dialogId, long topicId, boolean isChannel, MessageObject mo, boolean inChatSoundEnabled, int notifyOverride) {
    if (checkAccountSwitchSuppressed()) return;
    if (a != UserConfig.selectedAccount && !DrgPluginManager.isAccountEffectivelyActive(a)) return;
    try {
      if (mo == null || mo.isOut() || mo.isSending() || mo.messageOwner == null) return;
      if (mo.messageOwner.silent || mo.messageOwner instanceof TLRPC.TL_messageService) return;
      if (notifyOverride == 2) return;
      NotificationsController nc = NotificationsController.getInstance(a);
      if (notifyOverride == -1 && !nc.isGlobalNotificationsEnabled(dialogId, isChannel, mo.isReactionPush, mo.isStoryReactionPush)) {
        return;
      }
      if (MessagesController.getInstance(a).isDialogMuted(dialogId, topicId)) return;
      if (!markMsgSeen(a, mo.getId())) return;
      triggerEdgeGlow(0);
    } catch (Throwable ignored) {}
  }

  public static void triggerEdgeGlow(final int mode) {
    if (mode != 0) {
      long now = SystemClock.uptimeMillis();
      if (now - lastOutTriggerMs < 150L) return;
      lastOutTriggerMs = now;
    }
    DrgPluginManager.H.post(() -> {
      try {
        EdgeLineView gv = obtainEdgeView();
        if (gv != null) gv.pulse(mode);
      } catch (Throwable ignored) {}
    });
  }

  @TargetApi(31)
  private static boolean readCornerRadii31(View v, float ins, float[] out) {
    try {
      WindowInsets wi = v.getRootWindowInsets();
      if (wi == null) return false;
      int[] pos = {
          RoundedCorner.POSITION_TOP_LEFT,
          RoundedCorner.POSITION_TOP_RIGHT,
          RoundedCorner.POSITION_BOTTOM_RIGHT,
          RoundedCorner.POSITION_BOTTOM_LEFT
      };
      for (int i = 0; i < 4; i++) {
        RoundedCorner rc = wi.getRoundedCorner(pos[i]);
        float r = (rc != null) ? Math.max(0f, rc.getRadius() - ins) : 0f;
        out[i * 2] = r;
        out[i * 2 + 1] = r;
      }
      return true;
    } catch (Throwable ignored) {
      return false;
    }
  }

  private static class EdgeLineView extends View {
    private long pulseStartMs = 0L;
    private long durationMs = 1150L;
    private boolean notifActive = false;
    private float voiceFade = 0f;
    private float smoothVol = 0f;
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mat = new Matrix();
    private final RectF rf = new RectF();
    private final Path edgePath = new Path();
    private final float[] cornerRadii = new float[8];
    private SweepGradient grad;
    private int lastW = -1, lastH = -1;

    EdgeLineView(Context ctx) {
      super(ctx);
      glowPaint.setStyle(Paint.Style.STROKE);
      linePaint.setStyle(Paint.Style.STROKE);
    }

    void pulse(int mode) {
      pulseStartMs = SystemClock.uptimeMillis();
      durationMs = (mode == 0) ? 1150L : 800L;
      notifActive = true;
      if (getVisibility() != View.VISIBLE) setVisibility(View.VISIBLE);
      invalidate();
    }

    void wakeVoice() {
      if (getVisibility() != View.VISIBLE) setVisibility(View.VISIBLE);
      invalidate();
    }

    private void updateCornerRadii(float ins) {
      if (Build.VERSION.SDK_INT >= 31 && readCornerRadii31(this, ins, cornerRadii)) {
        return;
      }
      float defR = Math.max(0f, AndroidUtilities.dp(20) - ins);
      Arrays.fill(cornerRadii, defR);
    }

    @Override
    protected void onDraw(Canvas c) {
      int w = getWidth(), h = getHeight();
      if (w <= 0 || h <= 0) return;

      long now = SystemClock.uptimeMillis();

      float notifEnv = 0f;
      if (notifActive) {
        long elapsed = now - pulseStartMs;
        if (elapsed >= durationMs) {
          notifActive = false;
        } else if (elapsed < 90L) {
          notifEnv = 0.40f + 0.60f * (elapsed / 90f);
        } else {
          float t = (elapsed - 90f) / (float) Math.max(1L, durationMs - 90L);
          notifEnv = (float) Math.pow(Math.max(0f, 1f - t), 1.35);
        }
      }

      boolean voiceRec = DrgPluginManager.inChatScreen && (now - lastMicMs) < 380L;
      if (voiceRec) {
        voiceFade = Math.min(1f, voiceFade + 0.22f);
      } else {
        voiceFade = Math.max(0f, voiceFade - 0.12f);
      }

      if (!notifActive && voiceFade <= 0.01f) {
        voiceFade = 0f;
        setVisibility(View.GONE);
        return;
      }

      float targetVol = voiceRec ? Math.max(0.05f, micLevel) : 0f;
      smoothVol = smoothVol * 0.52f + targetVol * 0.48f;
      float voiceEnv = voiceFade * (0.36f + 0.64f * smoothVol);
      float env = Math.max(notifEnv, voiceEnv);

      if (grad == null || w != lastW || h != lastH) {
        lastW = w; lastH = h;
        grad = new SweepGradient(w * 0.5f, h * 0.5f, DEEP_BLUE_COLORS, null);
      }

      float rot = ((now % 2400L) / 2400f) * 360f;
      mat.setRotate(rot, w * 0.5f, h * 0.5f);
      grad.setLocalMatrix(mat);

      float glowW = AndroidUtilities.dpf2(6.2f) + voiceFade * smoothVol * AndroidUtilities.dpf2(8.5f);
      float lineW = AndroidUtilities.dpf2(2.6f) + voiceFade * smoothVol * AndroidUtilities.dpf2(2.0f);
      glowPaint.setStrokeWidth(glowW);
      linePaint.setStrokeWidth(lineW);

      float ins = Math.max(AndroidUtilities.dpf2(2.0f), lineW * 0.65f);
      rf.set(ins, ins, w - ins, h - ins);
      updateCornerRadii(ins);
      edgePath.reset();
      edgePath.addRoundRect(rf, cornerRadii, Path.Direction.CW);

      glowPaint.setShader(grad);
      glowPaint.setAlpha((int) (Math.min(165f, (95f + voiceFade * smoothVol * 65f) * env)));
      c.drawPath(edgePath, glowPaint);

      linePaint.setShader(grad);
      linePaint.setAlpha((int) (245 * env));
      c.drawPath(edgePath, linePaint);

      if (isAttachedToWindow()) postInvalidateDelayed(20L);
    }
  }

  // ===== 4. SUBTLE DEEP-BLUE GLASS RIM ON COMPACT POPUP MENUS (NOT MESSAGE SCRIM) =====

  private static boolean hasScrimOrReactions(View v) {
    if (v == null) return false;
    String cn = v.getClass().getSimpleName();
    if (cn.contains("Scrim") || cn.contains("Reaction")) return true;
    if (v instanceof ViewGroup) {
      ViewGroup vg = (ViewGroup) v;
      for (int i = 0; i < vg.getChildCount(); i++) {
        if (hasScrimOrReactions(vg.getChildAt(i))) return true;
      }
    }
    return false;
  }

  public static void stylePopupGlass(final ActionBarPopupWindow pw) {
    if (pw == null || Build.VERSION.SDK_INT < 23) return;
    DrgPluginManager.H.postDelayed(() -> {
      try {
        if (!Theme.isCurrentThemeDark()) return;
        View cv = pw.getContentView();
        if (cv == null || cv.getForeground() != null) return;
        if (hasScrimOrReactions(cv)) return;
        if (!cv.getClass().getSimpleName().contains("ActionBarPopupWindowLayout")) return;
        if (cv.getWidth() <= 0 || cv.getWidth() > AndroidUtilities.dp(300)) return;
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
                new int[]{0x480C266E, 0x36153E9E, 0x2606133B}, null, Shader.TileMode.CLAMP));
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
