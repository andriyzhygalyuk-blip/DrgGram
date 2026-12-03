package org.telegram.messenger;

import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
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
    } catch (Throwable ignored) {}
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

  // ===== 2. CHAT INPUT DEEP-BLUE BORDER + ALWAYS-ON GEMINI EXPRESSIVE ACTION ORB =====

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

  public static void attachChatInputGlow(final View chatRoot) {
    if (!(chatRoot instanceof ViewGroup)) return;
    for (int delay : new int[]{120, 360, 750}) {
      DrgPluginManager.H.postDelayed(() -> {
        try {
          if (!chatRoot.isAttachedToWindow()) return;
          ViewGroup rootVg = (ViewGroup) chatRoot;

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
          if (fEnter.findViewWithTag("drg_input_glow") == null) {
            InputGlowOverlay overlay = new InputGlowOverlay(fEnter.getContext(), fEnter);
            overlay.setTag("drg_input_glow");
            overlay.setClickable(false);
            overlay.setFocusable(false);
            fEnter.addView(overlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ));
          }

          styleEnterActionButtons(fEnter);
          if (!Boolean.TRUE.equals(fEnter.getTag(0x7F000031))) {
            fEnter.setTag(0x7F000031, Boolean.TRUE);
            fEnter.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> styleEnterActionButtons(fEnter));
          }
        } catch (Throwable ignored) {}
      }, delay);
    }
  }

  private static void styleEnterActionButtons(ViewGroup enterView) {
    if (enterView == null) return;
    for (String fname : new String[]{"audioVideoButtonContainer", "recordAudioVideoButton", "sendButton"}) {
      try {
        Field f = findField(enterView.getClass(), fname);
        if (f == null) continue;
        Object val = f.get(enterView);
        if (val instanceof View) {
          View btn = (View) val;
          if (hasOrbParent(btn, enterView)) continue;
          applyGeminiOrbToButton(btn, "audioVideoButtonContainer".equals(fname) || "recordAudioVideoButton".equals(fname));
        }
      } catch (Throwable ignored) {}
    }
  }

  private static boolean hasOrbParent(View v, View stopAt) {
    ViewParent p = v.getParent();
    while (p instanceof View && p != stopAt) {
      View pv = (View) p;
      if (pv.getBackground() instanceof GeminiOrbDrawable || pv.findViewWithTag("drg_orb_child") != null) {
        return true;
      }
      p = p.getParent();
    }
    return false;
  }

  private static void muteNativeButtonCircle(View v) {
    if (v == null) return;
    try {
      Class<?> cls = v.getClass();
      while (cls != null && cls != View.class && cls != Object.class) {
        for (Field f : cls.getDeclaredFields()) {
          Class<?> ft = f.getType();
          if (Drawable.class.isAssignableFrom(ft)) {
            f.setAccessible(true);
            Object obj = f.get(v);
            if (obj instanceof Drawable && !(obj instanceof GeminiOrbDrawable)) {
              String dcn = obj.getClass().getSimpleName();
              if (dcn.contains("Blur") || dcn.contains("Shape") || dcn.contains("Gradient") || dcn.contains("Selector") || dcn.contains("Ripple") || dcn.contains("Color") || dcn.contains("Circle")) {
                ((Drawable) obj).setAlpha(0);
              }
            }
          } else if (Paint.class.isAssignableFrom(ft)) {
            f.setAccessible(true);
            Object obj = f.get(v);
            if (obj instanceof Paint) {
              Paint p = (Paint) obj;
              int rgb = p.getColor() & 0x00FFFFFF;
              if (rgb != 0x00FFFFFF && p.getAlpha() > 0) {
                p.setAlpha(0);
              }
            }
          }
        }
        cls = cls.getSuperclass();
      }
    } catch (Throwable ignored) {}
  }

  private static void forceLayoutOrbChild(ViewGroup vg, View orb) {
    int w = vg.getWidth(), h = vg.getHeight();
    if (w > 0 && h > 0 && (orb.getWidth() != w || orb.getHeight() != h)) {
      orb.measure(
          View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
      );
      orb.layout(0, 0, w, h);
    }
  }

  private static void applyGeminiOrbToButton(final View btn, final boolean tintAudioLottie) {
    if (btn == null) return;
    muteNativeButtonCircle(btn);
    if (btn instanceof ViewGroup) {
      final ViewGroup vg = (ViewGroup) btn;
      if (!(vg.getBackground() instanceof GeminiOrbDrawable)) {
        vg.setBackground(new GeminiOrbDrawable(vg));
      }
      View existing = vg.findViewWithTag("drg_orb_child");
      if (existing == null) {
        final View orb = new View(vg.getContext());
        orb.setTag("drg_orb_child");
        orb.setClickable(false);
        orb.setFocusable(false);
        orb.setBackground(new GeminiOrbDrawable(btn));
        vg.addView(orb, 0, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        forceLayoutOrbChild(vg, orb);
        vg.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> forceLayoutOrbChild(vg, orb));
      } else {
        if (vg.indexOfChild(existing) != 0) {
          vg.removeView(existing);
          vg.addView(existing, 0);
        }
        forceLayoutOrbChild(vg, existing);
      }
      for (int i = 0; i < vg.getChildCount(); i++) {
        View ch = vg.getChildAt(i);
        if (!"drg_orb_child".equals(ch.getTag())) {
          if (ch.getBackground() != null && !(ch.getBackground() instanceof GeminiOrbDrawable)) {
            ch.setBackground(null);
          }
          muteNativeButtonCircle(ch);
        }
      }
      if (tintAudioLottie) {
        tintPureLottieChildren(vg);
      }
    } else if (!(btn.getBackground() instanceof GeminiOrbDrawable)) {
      btn.setBackground(new GeminiOrbDrawable(btn));
    }
  }

  private static void tintPureLottieChildren(ViewGroup vg) {
    for (int i = 0; i < vg.getChildCount(); i++) {
      View ch = vg.getChildAt(i);
      if ("drg_orb_child".equals(ch.getTag())) continue;
      if (ch instanceof ImageView) {
        ImageView iv = (ImageView) ch;
        Drawable d = iv.getDrawable();
        if (d != null) {
          String dcn = d.getClass().getSimpleName();
          if (dcn.contains("RLottie") || d instanceof BitmapDrawable) {
            if (iv.getColorFilter() != WHITE_ICON_FILTER) {
              iv.setColorFilter(WHITE_ICON_FILTER);
            }
          }
        }
      } else if (ch instanceof ViewGroup) {
        tintPureLottieChildren((ViewGroup) ch);
      }
    }
  }

  private static class GeminiOrbDrawable extends Drawable {
    private final WeakReference<View> hostRef;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix mat = new Matrix();
    private float pressAnim = 0f;
    private boolean tickScheduled = false;

    GeminiOrbDrawable(View host) {
      this.hostRef = new WeakReference<>(host);
      fillPaint.setStyle(Paint.Style.FILL);
      sheenPaint.setStyle(Paint.Style.FILL);
      rimPaint.setStyle(Paint.Style.STROKE);
      rimPaint.setStrokeWidth(AndroidUtilities.dpf2(1.0f));
      pressPaint.setStyle(Paint.Style.FILL);
    }

    private final Runnable tick = new Runnable() {
      @Override
      public void run() {
        tickScheduled = false;
        View h = hostRef.get();
        if (h == null || !h.isAttachedToWindow()) return;
        if (h.isShown()) {
          invalidateSelf();
          h.invalidate();
          tickScheduled = true;
          h.postDelayed(this, 40L);
        } else {
          tickScheduled = true;
          h.postDelayed(this, 280L);
        }
      }
    };

    @Override
    public void draw(Canvas c) {
      View h = hostRef.get();
      if (h instanceof ViewGroup) {
        tintPureLottieChildren((ViewGroup) h);
      }

      Rect b = getBounds();
      float w = b.width(), hh = b.height();
      if (w <= 0 || hh <= 0) return;

      boolean pressed = h != null && h.isPressed();
      if (pressed) {
        pressAnim = Math.min(1f, pressAnim + 0.35f);
      } else {
        pressAnim = Math.max(0f, pressAnim - 0.16f);
      }

      float ins = AndroidUtilities.dpf2(1.8f);
      float size = Math.min(w, hh) - ins * 2f;
      if (size <= 0) return;
      float cx = b.exactCenterX();
      float cy = b.exactCenterY();
      if (Math.abs(w - hh) <= AndroidUtilities.dp(6)) {
        float r = size * 0.5f;
        rf.set(cx - r, cy - r, cx + r, cy + r);
      } else {
        rf.set(b.left + ins, b.top + ins, b.right - ins, b.bottom - ins);
      }
      float rad = Math.min(rf.width(), rf.height()) * 0.5f;

      long now = SystemClock.uptimeMillis();
      float phase = ((now % 4200L) / 4200f);
      float drift = (float) Math.sin(phase * Math.PI * 2.0) * rf.width() * 0.22f;
      LinearGradient baseGrad = new LinearGradient(
          rf.left - drift, rf.top, rf.right - drift, rf.bottom,
          GEMINI_ORB_COLORS, null, Shader.TileMode.CLAMP
      );
      mat.setRotate((float) Math.sin(phase * Math.PI * 2.0) * 14f, cx, cy);
      baseGrad.setLocalMatrix(mat);
      fillPaint.setShader(baseGrad);
      c.drawRoundRect(rf, rad, rad, fillPaint);

      sheenPaint.setShader(new RadialGradient(
          rf.left + rf.width() * 0.34f, rf.top + rf.height() * 0.28f,
          Math.max(1f, rad * 1.15f),
          new int[]{0x5C93C5FD, 0x1E60A5FA, 0x00000000},
          new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP
      ));
      c.drawRoundRect(rf, rad, rad, sheenPaint);

      if (pressAnim > 0.01f) {
        pressPaint.setColor(0xFFFFFFFF);
        pressPaint.setAlpha((int) (60 * pressAnim));
        c.drawRoundRect(rf, rad, rad, pressPaint);
      }

      rimPaint.setShader(new LinearGradient(
          rf.left, rf.top, rf.right, rf.bottom,
          new int[]{0x88BFDBFE, 0x353B82F6, 0x4A1E3A8A}, null, Shader.TileMode.CLAMP
      ));
      c.drawRoundRect(rf, rad, rad, rimPaint);

      if (h != null && !tickScheduled) {
        tickScheduled = true;
        h.postDelayed(tick, 40L);
      }
    }

    @Override public void setAlpha(int a) { fillPaint.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter cf) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
  }

  private static class InputGlowOverlay extends View {
    private final ViewGroup enterView;
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix mat = new Matrix();
    private final int[] myLoc = new int[2], boxLoc = new int[2];
    private SweepGradient grad;
    private float lastCx = -1, lastCy = -1;
    private long lastBtnSyncMs = 0L;
    private EditText cachedEt;
    private View cachedBox;

    InputGlowOverlay(Context ctx, ViewGroup enterView) {
      super(ctx);
      this.enterView = enterView;
      rimPaint.setStyle(Paint.Style.STROKE);
      rimPaint.setStrokeWidth(AndroidUtilities.dpf2(1.8f));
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

    @Override
    protected void onDraw(Canvas c) {
      if (!isAttachedToWindow()) return;
      long now = SystemClock.uptimeMillis();
      if (now - lastBtnSyncMs > 320L) {
        lastBtnSyncMs = now;
        styleEnterActionButtons(enterView);
      }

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

      // Draw directly along cachedBox's outer edge so no white sliver peeks out
      float ins = 0f;
      rf.set(x + ins, y + ins, x + bw - ins, y + bh - ins);
      float rad = (bh <= AndroidUtilities.dp(56)) ? (rf.height() * 0.5f) : Math.min(AndroidUtilities.dpf2(24f), rf.height() * 0.5f);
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
      rimPaint.setAlpha(focused ? (dark ? 225 : 200) : (dark ? 120 : 90));
      c.drawRoundRect(rf, rad, rad, rimPaint);

      postInvalidateDelayed(focused ? 33L : 66L);
    }
  }

  // ===== 3. CRISP DARK-BLUE PERIMETER LINE (ADAPTIVE DISPLAY CORNERS + 1 FLASH/MSG) =====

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
    if (ups == null || !DrgPluginManager.startupUiReady) return;
    if (a != UserConfig.selectedAccount && !DrgPluginManager.isAccountEffectivelyActive(a)) return;
    try {
      boolean shouldFlash = false;
      for (int i = 0; i < ups.size(); i++) {
        TLRPC.Update u = ups.get(i);
        if (u == null) continue;
        String cn = u.getClass().getSimpleName();
        if (cn.contains("updateNewMessage") || cn.contains("updateNewChannelMessage") || cn.contains("updateNewScheduledMessage")) {
          Object mo = u.getClass().getField("message").get(u);
          if (mo instanceof TLRPC.Message) {
            TLRPC.Message m = (TLRPC.Message) mo;
            if (!m.out && markMsgSeen(a, m.id)) {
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
    if (a != UserConfig.selectedAccount && !DrgPluginManager.isAccountEffectivelyActive(a)) return;
    try {
      int nowSec = 0;
      try { nowSec = ConnectionsManager.getInstance(a).getCurrentTime(); } catch (Throwable ignored) {}
      if (nowSec <= 0) nowSec = (int) (System.currentTimeMillis() / 1000L);
      boolean shouldFlash = false;
      for (int i = 0; i < msgs.size(); i++) {
        MessageObject mo = msgs.get(i);
        if (mo == null || mo.isOut() || mo.isSending() || mo.messageOwner == null) continue;
        if (Math.abs(nowSec - mo.messageOwner.date) <= 90) {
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
