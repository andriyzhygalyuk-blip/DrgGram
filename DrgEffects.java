package org.telegram.messenger;

import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.LaunchActivity;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

public class DrgEffects {
  public static final int[] DEEP_BLUE_COLORS = {
      0xFF0A1E54, 0xFF1D4ED8, 0xFF1E3A8A, 0xFF2563EB, 0xFF0A1E54
  };
  private static final int[] GEMINI_ORB_COLORS = {
      0xFF0A1D56, 0xFF1D4ED8, 0xFF38BDF8, 0xFF2563EB, 0xFF0B1F5C
  };
  private static final PorterDuffColorFilter WHITE_ICON_FILTER =
      new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN);

  private static volatile float micLevel = 0f;
  private static volatile long lastMicMs = 0L;
  private static volatile long lastMsgGlowMs = 0L;
  private static volatile long lastOutTriggerMs = 0L;
  private static volatile long lastVoiceWakeMs = 0L;
  private static volatile long suppressGlowUntilMs = 0L;
  private static volatile int lastTrackedAcc = -1;
  private static volatile WeakReference<EdgeLineView> activeEdgeView = new WeakReference<>(null);
  private static final Set<String> seenMsgKeys = Collections.synchronizedSet(new LinkedHashSet<>());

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

  // ===== 2. CHAT INPUT BORDER + GEMINI ORB (IDLE, TYPING, AND RECORDCIRCLE) =====

  private static void collectViews(View v, List<View> out) {
    if (v == null) return;
    out.add(v);
    if (v instanceof ViewGroup) {
      ViewGroup vg = (ViewGroup) v;
      for (int i = 0; i < vg.getChildCount(); i++) collectViews(vg.getChildAt(i), out);
    }
  }

  private static boolean isClassOrSuper(Class<?> cls, String namePart) {
    while (cls != null && cls != Object.class) {
      if (cls.getSimpleName().contains(namePart)) return true;
      cls = cls.getSuperclass();
    }
    return false;
  }

  private static Field findField(Class<?> cls, String name) {
    while (cls != null && cls != Object.class) {
      try {
        Field f = cls.getDeclaredField(name);
        f.setAccessible(true);
        return f;
      } catch (Throwable ignored) {}
      cls = cls.getSuperclass();
    }
    return null;
  }

  private static Method findMethod(Class<?> cls, String name) {
    while (cls != null && cls != Object.class) {
      try {
        Method m = cls.getDeclaredMethod(name);
        m.setAccessible(true);
        return m;
      } catch (Throwable ignored) {}
      cls = cls.getSuperclass();
    }
    return null;
  }

  private static boolean isEffectivelyVisible(View v, View stopAt) {
    View cur = v;
    while (cur != null) {
      if (cur.getVisibility() != View.VISIBLE || cur.getAlpha() < 0.04f
          || cur.getScaleX() < 0.04f || cur.getScaleY() < 0.04f) {
        return false;
      }
      if (cur == stopAt) break;
      ViewParent p = cur.getParent();
      cur = (p instanceof View) ? (View) p : null;
    }
    return true;
  }

  public static void attachChatInputGlow(final View chatRoot) {
    if (!(chatRoot instanceof ViewGroup)) return;
    for (int delay : new int[]{100, 320, 700}) {
      DrgPluginManager.H.postDelayed(() -> {
        try {
          if (!chatRoot.isAttachedToWindow()) return;
          final ViewGroup rootVg = (ViewGroup) chatRoot;

          View oldVoice = rootVg.findViewWithTag("drg_voice_circle_aura");
          if (oldVoice != null) rootVg.removeView(oldVoice);

          List<View> all = new ArrayList<>();
          collectViews(rootVg, all);
          ViewGroup enterView = null;
          for (View v : all) {
            if (v instanceof ViewGroup && isClassOrSuper(v.getClass(), "ChatActivityEnterView")) {
              enterView = (ViewGroup) v;
              break;
            }
          }
          if (enterView == null) return;

          final ViewGroup fEnter = enterView;
          View ex = fEnter.findViewWithTag("drg_input_glow");
          if (ex != null) {
            ex.bringToFront();
          } else {
            InputGlowOverlay overlay = new InputGlowOverlay(fEnter.getContext(), fEnter);
            overlay.setTag("drg_input_glow");
            overlay.setClickable(false);
            overlay.setFocusable(false);
            if (Build.VERSION.SDK_INT >= 21) overlay.setElevation(AndroidUtilities.dp(12));
            fEnter.addView(overlay, new ViewGroup.LayoutParams(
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
          }

          View exRc = rootVg.findViewWithTag("drg_record_orb_overlay");
          if (exRc != null) {
            exRc.bringToFront();
          } else {
            final RecordCircleGeminiOverlay rcOverlay = new RecordCircleGeminiOverlay(rootVg.getContext(), rootVg, fEnter);
            rcOverlay.setTag("drg_record_orb_overlay");
            rcOverlay.setClickable(false);
            rcOverlay.setFocusable(false);
            if (Build.VERSION.SDK_INT >= 21) rcOverlay.setElevation(AndroidUtilities.dp(16));
            rootVg.addView(rcOverlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ));
            rcOverlay.bringToFront();

            rootVg.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
              @Override public void onChildViewAdded(View p, View ch) {
                View ov = rootVg.findViewWithTag("drg_record_orb_overlay");
                if (ov != null && ov != ch) ov.bringToFront();
              }
              @Override public void onChildViewRemoved(View p, View ch) {}
            });
          }
        } catch (Throwable ignored) {}
      }, delay);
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
    if (d.getClass().getSimpleName().contains("CombinedDrawable")) {
      try {
        Method gm = d.getClass().getMethod("getIcon");
        Object ic = gm.invoke(d);
        if (ic instanceof Drawable) return (Drawable) ic;
      } catch (Throwable ignored) {}
    }
    return isPureBackgroundDrawable(d) ? null : d;
  }

  private static boolean drawCenteredIcons(Canvas c, View v, View stopAt, float orbCx, float orbCy, float orbAlpha) {
    if (!isEffectivelyVisible(v, stopAt)) return false;
    if (v instanceof ImageView) {
      ImageView iv = (ImageView) v;
      Drawable icon = extractIconDrawable(iv.getDrawable());
      if (icon == null) return false;

      Rect oldB = new Rect(icon.getBounds());
      boolean tempBounds = false;
      if (oldB.width() <= 0 || oldB.height() <= 0) {
        int iw = icon.getIntrinsicWidth() > 0 ? icon.getIntrinsicWidth() : AndroidUtilities.dp(24);
        int ih = icon.getIntrinsicHeight() > 0 ? icon.getIntrinsicHeight() : AndroidUtilities.dp(24);
        icon.setBounds(0, 0, iw, ih);
        tempBounds = true;
      }
      Rect drawB = icon.getBounds();
      ColorFilter prevCf = (Build.VERSION.SDK_INT >= 21) ? icon.getColorFilter() : null;
      int prevAlpha = icon.getAlpha();

      c.save();
      c.translate(orbCx, orbCy);
      if (v.getScaleX() != 1f || v.getScaleY() != 1f) {
        c.scale(v.getScaleX(), v.getScaleY());
      }
      c.translate(-drawB.exactCenterX(), -drawB.exactCenterY());
      icon.setColorFilter(WHITE_ICON_FILTER);
      icon.setAlpha(Math.round(255f * v.getAlpha() * orbAlpha));
      icon.draw(c);
      icon.setAlpha(prevAlpha);
      icon.setColorFilter(prevCf);
      c.restore();

      if (tempBounds) icon.setBounds(oldB);
      return true;
    } else if (v instanceof ViewGroup) {
      ViewGroup vg = (ViewGroup) v;
      boolean drew = false;
      for (int i = 0; i < vg.getChildCount(); i++) {
        if (drawCenteredIcons(c, vg.getChildAt(i), stopAt, orbCx, orbCy, orbAlpha)) drew = true;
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

  private static void drawGeminiOrbShape(Canvas c, float cx, float cy, float orbR, int alpha, boolean pressed, float pressAnim, RectF tmpRf, Matrix tmpMat, Paint fillP, Paint sheenP, Paint pressP, Paint rimP) {
    if (orbR <= 1f || alpha <= 1) return;
    tmpRf.set(cx - orbR, cy - orbR, cx + orbR, cy + orbR);

    long now = SystemClock.uptimeMillis();
    float phase = ((now % 4200L) / 4200f);
    float drift = (float) Math.sin(phase * Math.PI * 2.0) * orbR * 0.44f;
    LinearGradient baseGrad = new LinearGradient(
        tmpRf.left - drift, tmpRf.top, tmpRf.right - drift, tmpRf.bottom,
        GEMINI_ORB_COLORS, null, Shader.TileMode.CLAMP
    );
    tmpMat.setRotate((float) Math.sin(phase * Math.PI * 2.0) * 14f, cx, cy);
    baseGrad.setLocalMatrix(tmpMat);
    fillP.setShader(baseGrad);
    fillP.setAlpha(alpha);
    c.drawCircle(cx, cy, orbR, fillP);

    sheenP.setShader(new RadialGradient(
        tmpRf.left + orbR * 0.68f, tmpRf.top + orbR * 0.56f,
        Math.max(1f, orbR * 1.15f),
        new int[]{0x6493C5FD, 0x2260A5FA, 0x00000000},
        new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP
    ));
    sheenP.setAlpha(alpha);
    c.drawCircle(cx, cy, orbR, sheenP);

    if (pressAnim > 0.01f) {
      pressP.setColor(0xFFFFFFFF);
      pressP.setAlpha(Math.round(60 * pressAnim * (alpha / 255f)));
      c.drawCircle(cx, cy, orbR, pressP);
    }

    rimP.setShader(new LinearGradient(
        tmpRf.left, tmpRf.top, tmpRf.right, tmpRf.bottom,
        new int[]{0x99BFDBFE, 0x403B82F6, 0x551E3A8A}, null, Shader.TileMode.CLAMP
    ));
    rimP.setAlpha(alpha);
    c.drawCircle(cx, cy, orbR, rimP);
  }

  private static class RecordCircleGeminiOverlay extends View {
    private final ViewGroup rootVg;
    private final ViewGroup enterView;
    private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix mat = new Matrix();
    private final int[] myLoc = new int[2], rcLoc = new int[2];

    private View cachedRc = null;
    private Field fCx, fCy, fRadius, fSendProg, fSeekProg, fMicDrw, fCamDrw, fSendDrw, fHasRecVid;
    private Method mIsInVidMode;
    private boolean rcResolved = false;

    RecordCircleGeminiOverlay(Context ctx, ViewGroup rootVg, ViewGroup enterView) {
      super(ctx);
      this.rootVg = rootVg;
      this.enterView = enterView;
      fillP.setStyle(Paint.Style.FILL);
      sheenP.setStyle(Paint.Style.FILL);
      rimP.setStyle(Paint.Style.STROKE);
      rimP.setStrokeWidth(AndroidUtilities.dpf2(1.2f));
      pressP.setStyle(Paint.Style.FILL);
    }

    private View findRecordCircle() {
      if (cachedRc != null && cachedRc.isAttachedToWindow()) return cachedRc;
      cachedRc = null;
      rcResolved = false;
      try {
        Field fr = findField(enterView.getClass(), "recordCircle");
        if (fr != null) {
          Object val = fr.get(enterView);
          if (val instanceof View) cachedRc = (View) val;
        }
      } catch (Throwable ignored) {}
      if (cachedRc == null) {
        List<View> all = new ArrayList<>();
        collectViews(rootVg, all);
        for (View v : all) {
          if (v != this && isClassOrSuper(v.getClass(), "RecordCircle")) {
            cachedRc = v;
            break;
          }
        }
      }
      if (cachedRc != null && !rcResolved) {
        rcResolved = true;
        Class<?> rcCls = cachedRc.getClass();
        fCx = findField(rcCls, "drawingCx");
        fCy = findField(rcCls, "drawingCy");
        fRadius = findField(rcCls, "drawingCircleRadius");
        fSendProg = findField(rcCls, "progressToSendButton");
        fSeekProg = findField(rcCls, "progressToSeekbarStep3");
        fMicDrw = findField(rcCls, "micDrawable");
        fCamDrw = findField(rcCls, "cameraDrawable");
        fSendDrw = findField(rcCls, "sendDrawable");
        fHasRecVid = findField(enterView.getClass(), "hasRecordVideo");
        mIsInVidMode = findMethod(enterView.getClass(), "isInVideoMode");
      }
      return cachedRc;
    }

    private void drawIconWhite(Canvas c, Drawable d, int alpha) {
      if (d == null || alpha <= 1) return;
      ColorFilter prevCf = (Build.VERSION.SDK_INT >= 21) ? d.getColorFilter() : null;
      int prevA = d.getAlpha();
      d.setColorFilter(WHITE_ICON_FILTER);
      d.setAlpha(alpha);
      d.draw(c);
      d.setAlpha(prevA);
      d.setColorFilter(prevCf);
    }

    @Override
    protected void onDraw(Canvas c) {
      if (!isAttachedToWindow()) return;
      View rc = findRecordCircle();
      if (rc == null || rc.getVisibility() != View.VISIBLE || rc.getAlpha() < 0.04f) {
        return;
      }
      try {
        float seekProg = (fSeekProg != null) ? fSeekProg.getFloat(rc) : 0f;
        float rad = (fRadius != null) ? fRadius.getFloat(rc) : 0f;
        float cx = (fCx != null) ? fCx.getFloat(rc) : 0f;
        float cy = (fCy != null) ? fCy.getFloat(rc) : 0f;
        if (seekProg >= 0.25f || rad <= AndroidUtilities.dp(3)) {
          postInvalidateDelayed(33L);
          return;
        }
        float sendProg = (fSendProg != null) ? fSendProg.getFloat(rc) : 0f;
        Drawable micD = (fMicDrw != null) ? (Drawable) fMicDrw.get(rc) : null;
        Drawable camD = (fCamDrw != null) ? (Drawable) fCamDrw.get(rc) : null;
        Drawable sndD = (fSendDrw != null) ? (Drawable) fSendDrw.get(rc) : null;

        boolean isVid = false;
        try {
          boolean hasVid = fHasRecVid != null && fHasRecVid.getBoolean(enterView);
          boolean inVid = mIsInVidMode != null && Boolean.TRUE.equals(mIsInVidMode.invoke(enterView));
          isVid = hasVid && inVid;
        } catch (Throwable ignored) {}

        getLocationInWindow(myLoc);
        rc.getLocationInWindow(rcLoc);
        float ox = rcLoc[0] - myLoc[0];
        float oy = rcLoc[1] - myLoc[1];

        int alpha = Math.round(255f * rc.getAlpha() * Math.max(0f, 1f - seekProg * 4f));

        c.save();
        c.translate(ox, oy);
        drawGeminiOrbShape(c, cx, cy, rad, alpha, false, 0f, rf, mat, fillP, sheenP, pressP, rimP);

        Drawable activeModeDrw = isVid ? (camD != null ? camD : micD) : micD;
        if (sendProg < 0.99f) {
          drawIconWhite(c, activeModeDrw, Math.round(alpha * (1f - sendProg)));
        }
        if (sendProg > 0.01f) {
          drawIconWhite(c, sndD, Math.round(alpha * sendProg));
        }
        c.restore();

        postInvalidateDelayed(25L);
      } catch (Throwable ignored) {}
    }
  }

  private static class InputGlowOverlay extends View {
    private final ViewGroup enterView;
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbPressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final RectF orbRf = new RectF();
    private final Matrix mat = new Matrix();
    private final Matrix orbMat = new Matrix();
    private final int[] myLoc = new int[2], boxLoc = new int[2], btnLoc = new int[2];
    private SweepGradient grad;
    private float lastCx = -1, lastCy = -1;
    private float pressAnim = 0f;
    private EditText cachedEt;
    private View cachedBox;
    private View sendButtonView = null;
    private View avContainerView = null;
    private View avIconView = null;
    private View recCircleView = null;
    private boolean fieldsResolved = false;

    InputGlowOverlay(Context ctx, ViewGroup enterView) {
      super(ctx);
      this.enterView = enterView;
      rimPaint.setStyle(Paint.Style.STROKE);
      rimPaint.setStrokeWidth(AndroidUtilities.dpf2(2.4f));
      orbFillPaint.setStyle(Paint.Style.FILL);
      orbSheenPaint.setStyle(Paint.Style.FILL);
      orbRimPaint.setStyle(Paint.Style.STROKE);
      orbRimPaint.setStrokeWidth(AndroidUtilities.dpf2(1.05f));
      orbPressPaint.setStyle(Paint.Style.FILL);
    }

    private void resolveFieldsOnce() {
      if (fieldsResolved) return;
      fieldsResolved = true;
      try {
        Field fs = findField(enterView.getClass(), "sendButton");
        if (fs != null && fs.get(enterView) instanceof View) sendButtonView = (View) fs.get(enterView);
      } catch (Throwable ignored) {}
      try {
        Field fa = findField(enterView.getClass(), "audioVideoButtonContainer");
        if (fa != null && fa.get(enterView) instanceof View) avContainerView = (View) fa.get(enterView);
      } catch (Throwable ignored) {}
      try {
        Field fi = findField(enterView.getClass(), "audioVideoSendButton");
        if (fi != null && fi.get(enterView) instanceof View) avIconView = (View) fi.get(enterView);
      } catch (Throwable ignored) {}
      try {
        Field fr = findField(enterView.getClass(), "recordCircle");
        if (fr != null && fr.get(enterView) instanceof View) recCircleView = (View) fr.get(enterView);
      } catch (Throwable ignored) {}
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
    }

    private boolean isInsideBoxRightZone(View btn, float boxRight, float boxBottom, float boxH) {
      if (btn == null || !btn.isAttachedToWindow() || btn.getWidth() <= 0 || btn.getHeight() <= 0) return false;
      if (!isEffectivelyVisible(btn, enterView)) return false;
      btn.getLocationInWindow(btnLoc);
      float vx = btnLoc[0] - myLoc[0];
      float vy = btnLoc[1] - myLoc[1];
      float vCx = vx + btn.getWidth() * 0.5f;
      float vCy = vy + btn.getHeight() * 0.5f;
      float zoneLeft = boxRight - Math.max(boxH, AndroidUtilities.dp(52)) - AndroidUtilities.dp(6);
      float zoneTop = boxBottom - Math.max(boxH, AndroidUtilities.dp(54)) - AndroidUtilities.dp(6);
      return vCx >= zoneLeft && vx + btn.getWidth() <= boxRight + AndroidUtilities.dp(10)
          && vCy >= zoneTop && vCy <= boxBottom + AndroidUtilities.dp(6);
    }

    @Override
    protected void onDraw(Canvas c) {
      if (!isAttachedToWindow()) return;
      resolveFieldsOnce();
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

      long now = SystemClock.uptimeMillis();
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
      float deg = ((now % 4500L) / 4500f) * 360f;
      mat.setRotate(deg, cx, cy);
      grad.setLocalMatrix(mat);

      rimPaint.setShader(grad);
      rimPaint.setAlpha(focused ? (dark ? 230 : 210) : (dark ? 130 : 95));
      c.drawRoundRect(rf, rad, rad, rimPaint);

      boolean hasText = cachedEt.getText() != null && cachedEt.getText().length() > 0;
      boolean sendVis = isInsideBoxRightZone(sendButtonView, x + bw, y + bh, bh);
      boolean avVis = isInsideBoxRightZone(avContainerView, x + bw, y + bh, bh);

      View targetBtn = null;
      boolean isSendMode = false;
      if (sendVis && (hasText || !avVis)) {
        targetBtn = sendButtonView;
        isSendMode = true;
      } else if (avVis) {
        targetBtn = avContainerView;
      }

      boolean rcShowing = recCircleView != null && recCircleView.getVisibility() == View.VISIBLE && recCircleView.getAlpha() > 0.25f;
      if (targetBtn != null && !rcShowing) {
        float btnScale = Math.min(1f, Math.min(targetBtn.getScaleX(), targetBtn.getScaleY()));
        float btnAlpha = Math.min(1f, targetBtn.getAlpha());
        float baseR = (bh <= AndroidUtilities.dp(56)) ? (rf.height() * 0.5f - AndroidUtilities.dpf2(2.2f)) : AndroidUtilities.dp(20);
        float orbR = baseR * btnScale;
        float orbCx = (bh <= AndroidUtilities.dp(56)) ? (rf.right - rf.height() * 0.5f) : (rf.right - AndroidUtilities.dp(22));
        float orbCy = (bh <= AndroidUtilities.dp(56)) ? rf.centerY() : (rf.bottom - AndroidUtilities.dp(22));

        if (orbR > AndroidUtilities.dp(6) && btnAlpha > 0.04f) {
          boolean pressed = targetBtn.isPressed();
          if (pressed) pressAnim = Math.min(1f, pressAnim + 0.35f);
          else pressAnim = Math.max(0f, pressAnim - 0.16f);

          int aInt = Math.round(255f * btnAlpha);
          drawGeminiOrbShape(c, orbCx, orbCy, orbR, aInt, pressed, pressAnim, orbRf, orbMat, orbFillPaint, orbSheenPaint, orbPressPaint, orbRimPaint);

          if (isSendMode) {
            drawSendArrowFallback(c, getContext(), orbCx, orbCy, aInt);
          } else {
            View iconSource = (avIconView != null) ? avIconView : targetBtn;
            if (!drawCenteredIcons(c, iconSource, enterView, orbCx, orbCy, btnAlpha)) {
              drawMicFallback(c, orbCx, orbCy, aInt);
            }
          }
        }
      }

      postInvalidateDelayed(33L);
    }
  }

  // ===== 3. CRISP DARK-BLUE PERIMETER LINE (NO TAB/ACCOUNT-SWITCH FALSE TRIGGERS) =====

  private static boolean checkAccountSwitchSuppressed() {
    long now = SystemClock.uptimeMillis();
    int cur = UserConfig.selectedAccount;
    if (lastTrackedAcc != cur) {
      lastTrackedAcc = cur;
      suppressGlowUntilMs = now + 2600L;
      return true;
    }
    return now < suppressGlowUntilMs;
  }

  public static ViewGroup getLiveDecorRoot() {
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
      if (now - lastMsgGlowMs < 1500L) return false;
      lastMsgGlowMs = now;
      return true;
    }
    String key = a + "_" + mid;
    synchronized (seenMsgKeys) {
      if (seenMsgKeys.contains(key)) return false;
      if (seenMsgKeys.size() > 64) {
        Iterator<String> it = seenMsgKeys.iterator();
        if (it.hasNext()) { it.next(); it.remove(); }
      }
      seenMsgKeys.add(key);
    }
    lastMsgGlowMs = now;
    return true;
  }

  public static void onUpdates(int a, ArrayList<TLRPC.Update> ups) {
    if (ups == null || ups.isEmpty() || !DrgPluginManager.startupUiReady) return;
    if (checkAccountSwitchSuppressed()) return;
    if (a != UserConfig.selectedAccount && !DrgPluginManager.isAccountEffectivelyActive(a)) return;
    if (ups.size() > 12) return;
    try {
      boolean shouldFlash = false;
      for (int i = 0; i < ups.size(); i++) {
        TLRPC.Update u = ups.get(i);
        if (u == null) continue;
        String cn = u.getClass().getSimpleName();
        if (cn.contains("updateNewMessage") || cn.contains("updateNewChannelMessage")) {
          Object mo = u.getClass().getField("message").get(u);
          if (mo instanceof TLRPC.Message) {
            TLRPC.Message m = (TLRPC.Message) mo;
            if (!(m instanceof TLRPC.TL_messageService) && !m.out && markMsgSeen(a, m.id)) {
              shouldFlash = true;
            }
          }
        }
      }
      if (shouldFlash) triggerEdgeGlow(0);
    } catch (Throwable ignored) {}
  }

  public static void onInterfaceMessages(int a, ArrayList<MessageObject> msgs) {
    if (msgs == null || msgs.isEmpty() || !DrgPluginManager.startupUiReady) return;
    if (checkAccountSwitchSuppressed()) return;
    if (!DrgPluginManager.inChatScreen || a != UserConfig.selectedAccount) return;
    try {
      int nowSec = 0;
      try { nowSec = ConnectionsManager.getInstance(a).getCurrentTime(); } catch (Throwable ignored) {}
      if (nowSec <= 0) nowSec = (int) (System.currentTimeMillis() / 1000L);
      boolean shouldFlash = false;
      for (int i = 0; i < msgs.size(); i++) {
        MessageObject mo = msgs.get(i);
        if (mo == null || mo.isOut() || mo.isSending() || mo.messageOwner == null) continue;
        if (mo.messageOwner instanceof TLRPC.TL_messageService) continue;
        if (mo.getDialogId() == DrgPluginManager.lastDialogId && Math.abs(nowSec - mo.messageOwner.date) <= 20) {
          if (markMsgSeen(a, mo.getId())) {
            shouldFlash = true;
          }
        }
      }
      if (shouldFlash) triggerEdgeGlow(0);
    } catch (Throwable ignored) {}
  }

  public static void onNotification(int a) {
    if (!DrgPluginManager.startupUiReady) return;
    if (checkAccountSwitchSuppressed()) return;
    if (a != UserConfig.selectedAccount && !DrgPluginManager.isAccountEffectivelyActive(a)) return;
    long now = SystemClock.uptimeMillis();
    if (now - lastMsgGlowMs < 1500L) return;
    lastMsgGlowMs = now;
    triggerEdgeGlow(0);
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
                new int[]{0x481D4ED8, 0x362563EB, 0x261E3A8A}, null, Shader.TileMode.CLAMP));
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
