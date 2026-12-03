package org.telegram.messenger;

import android.content.Context;
import android.graphics.*;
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
  private static volatile float micLevel = 0f;
  private static volatile long lastMicMs = 0L;
  private static volatile long lastEdgeTriggerMs = 0L;
  private static volatile WeakReference<View> activeVoiceOverlay = new WeakReference<>(null);

  // ===== 1. REAL-TIME MIC AMPLITUDE FEED (drives RecordCircle rings) =====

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
    micLevel = micLevel * 0.42f + level * 0.58f;
    lastMicMs = SystemClock.uptimeMillis();
    View v = activeVoiceOverlay.get();
    if (v != null && v.isAttachedToWindow()) {
      v.postInvalidate();
    }
  }

  // ===== 2. CHAT INPUT DEEP-BLUE BORDER + RECORD BUTTON CIRCLE ANIMATION =====

  private static void collectViews(View v, List<View> out) {
    if (v == null) return;
    out.add(v);
    if (v instanceof ViewGroup) {
      ViewGroup vg = (ViewGroup) v;
      for (int i = 0; i < vg.getChildCount(); i++) collectViews(vg.getChildAt(i), out);
    }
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
    DrgPluginManager.H.postDelayed(() -> {
      try {
        if (!chatRoot.isAttachedToWindow()) return;
        ViewGroup rootVg = (ViewGroup) chatRoot;

        // 2a. Overlay on chatRoot that animates around the record mic button
        View oldVoice = rootVg.findViewWithTag("drg_voice_circle_aura");
        if (oldVoice != null) {
          activeVoiceOverlay = new WeakReference<>(oldVoice);
          oldVoice.bringToFront();
        } else {
          VoiceCircleAuraOverlay vAura = new VoiceCircleAuraOverlay(rootVg.getContext(), rootVg);
          vAura.setTag("drg_voice_circle_aura");
          vAura.setClickable(false);
          vAura.setFocusable(false);
          if (Build.VERSION.SDK_INT >= 21) vAura.setElevation(AndroidUtilities.dp(10));
          rootVg.addView(vAura, new ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT,
              ViewGroup.LayoutParams.MATCH_PARENT
          ));
          vAura.bringToFront();
          activeVoiceOverlay = new WeakReference<>(vAura);
        }

        // 2b. Deep-blue animated border around the message input pill
        List<View> all = new ArrayList<>();
        collectViews(rootVg, all);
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

  private static class VoiceCircleAuraOverlay extends View {
    private final ViewGroup chatRoot;
    private final Paint ring1Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring2Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mat = new Matrix();
    private final int[] myLoc = new int[2], targetLoc = new int[2], enterLoc = new int[2];
    private float fade = 0f;
    private float smoothLvl = 0f;
    private float echoLvl = 0f;

    VoiceCircleAuraOverlay(Context ctx, ViewGroup chatRoot) {
      super(ctx);
      this.chatRoot = chatRoot;
      ring1Paint.setStyle(Paint.Style.STROKE);
      ring1Paint.setStrokeWidth(AndroidUtilities.dpf2(2.2f));
      ring2Paint.setStyle(Paint.Style.STROKE);
      ring2Paint.setStrokeWidth(AndroidUtilities.dpf2(1.5f));
      rimPaint.setStyle(Paint.Style.STROKE);
      rimPaint.setStrokeWidth(AndroidUtilities.dpf2(2.6f));
    }

    private ViewGroup findEnterView(List<View> all) {
      for (View v : all) {
        if (v instanceof ViewGroup && v.getClass().getSimpleName().contains("ChatActivityEnterView") && v.isAttachedToWindow() && v.getWidth() > 0 && v.getHeight() > 0) {
          return (ViewGroup) v;
        }
      }
      return null;
    }

    private boolean resolveRecordButtonCenter(float[] out) {
      List<View> all = new ArrayList<>();
      collectViews(chatRoot, all);
      getLocationInWindow(myLoc);

      // 1. Only use RecordCircle directly if it is a small compact view (never MATCH_PARENT)
      int maxCompact = AndroidUtilities.dp(150);
      for (View v : all) {
        if (v == null || v == this || v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.2f) continue;
        String cn = v.getClass().getSimpleName();
        int vw = v.getWidth(), vh = v.getHeight();
        if (cn.contains("RecordCircle") && vw >= AndroidUtilities.dp(36) && vh >= AndroidUtilities.dp(36) && vw <= maxCompact && vh <= maxCompact) {
          v.getLocationInWindow(targetLoc);
          out[0] = (targetLoc[0] - myLoc[0]) + vw * 0.5f;
          out[1] = (targetLoc[1] - myLoc[1]) + vh * 0.5f;
          out[2] = Math.max(AndroidUtilities.dp(26), Math.min(Math.min(vw, vh) * 0.44f, AndroidUtilities.dp(44)));
          return true;
        }
      }

      // 2. Locate exact mic/send button inside ChatActivityEnterView
      ViewGroup enterView = findEnterView(all);
      if (enterView != null) {
        for (String fname : new String[]{"audioVideoButtonContainer", "recordAudioVideoButton", "sendButton"}) {
          try {
            Field f = findField(enterView.getClass(), fname);
            if (f != null) {
              Object val = f.get(enterView);
              if (val instanceof View) {
                View btn = (View) val;
                int bw = btn.getWidth(), bh = btn.getHeight();
                if (btn.isAttachedToWindow() && btn.getVisibility() != View.GONE && bw >= AndroidUtilities.dp(24) && bh >= AndroidUtilities.dp(24) && bw <= AndroidUtilities.dp(100) && bh <= AndroidUtilities.dp(100)) {
                  btn.getLocationInWindow(targetLoc);
                  out[0] = (targetLoc[0] - myLoc[0]) + bw * 0.5f;
                  out[1] = (targetLoc[1] - myLoc[1]) + bh * 0.5f;
                  out[2] = Math.max(AndroidUtilities.dp(26), Math.min(Math.min(bw, bh) * 0.55f, AndroidUtilities.dp(38)));
                  return true;
                }
              }
            }
          } catch (Throwable ignored) {}
        }

        // 3. Scan for bottom-right compact button inside enterView
        enterView.getLocationInWindow(enterLoc);
        int ew = enterView.getWidth(), eh = enterView.getHeight();
        List<View> eAll = new ArrayList<>();
        collectViews(enterView, eAll);
        View bestBtn = null;
        int bestRight = -1;
        for (View v : eAll) {
          if (v == null || v == enterView || v.getVisibility() == View.GONE) continue;
          int vw = v.getWidth(), vh = v.getHeight();
          if (vw < AndroidUtilities.dp(32) || vh < AndroidUtilities.dp(32) || vw > AndroidUtilities.dp(90) || vh > AndroidUtilities.dp(90)) continue;
          v.getLocationInWindow(targetLoc);
          int relX = targetLoc[0] - enterLoc[0];
          int relY = targetLoc[1] - enterLoc[1];
          if (relX >= ew * 0.72f && relY >= eh - AndroidUtilities.dp(80)) {
            if (relX + vw > bestRight) {
              bestRight = relX + vw;
              bestBtn = v;
            }
          }
        }
        if (bestBtn != null) {
          bestBtn.getLocationInWindow(targetLoc);
          out[0] = (targetLoc[0] - myLoc[0]) + bestBtn.getWidth() * 0.5f;
          out[1] = (targetLoc[1] - myLoc[1]) + bestBtn.getHeight() * 0.5f;
          out[2] = Math.max(AndroidUtilities.dp(26), Math.min(Math.min(bestBtn.getWidth(), bestBtn.getHeight()) * 0.55f, AndroidUtilities.dp(38)));
          return true;
        }

        // 4. Direct bottom-right anchor of ChatActivityEnterView
        out[0] = (enterLoc[0] - myLoc[0]) + ew - AndroidUtilities.dp(28);
        out[1] = (enterLoc[1] - myLoc[1]) + eh - AndroidUtilities.dp(25);
        out[2] = AndroidUtilities.dp(30);
        return true;
      }
      return false;
    }

    @Override
    protected void onDraw(Canvas c) {
      if (!isAttachedToWindow()) return;
      long idle = SystemClock.uptimeMillis() - lastMicMs;
      boolean active = idle < 380L && DrgPluginManager.inChatScreen;
      if (active) {
        fade = Math.min(1f, fade + 0.18f);
      } else {
        fade = Math.max(0f, fade - 0.14f);
        if (fade <= 0.01f) return;
      }

      float[] pos = new float[3];
      float cx, cy, baseR;
      if (resolveRecordButtonCenter(pos)) {
        cx = pos[0];
        cy = pos[1];
        baseR = pos[2];
      } else {
        cx = getWidth() - AndroidUtilities.dp(28);
        cy = getHeight() - AndroidUtilities.dp(26);
        baseR = AndroidUtilities.dp(30);
      }

      float targetLvl = active ? Math.max(0.08f, micLevel) : 0f;
      smoothLvl = smoothLvl * 0.62f + targetLvl * 0.38f;
      echoLvl = echoLvl * 0.80f + smoothLvl * 0.20f;

      // 1. Outer deep-blue echo wave ring
      float r2 = baseR + AndroidUtilities.dp(7) + echoLvl * AndroidUtilities.dp(24);
      ring2Paint.setColor(0xFF1E3A8A);
      ring2Paint.setAlpha((int) (145 * fade * (0.45f + 0.55f * echoLvl)));
      c.drawCircle(cx, cy, r2, ring2Paint);

      // 2. Mid royal-blue voice-reactive ring
      float r1 = baseR + AndroidUtilities.dp(3.5f) + smoothLvl * AndroidUtilities.dp(15);
      ring1Paint.setColor(0xFF1D4ED8);
      ring1Paint.setAlpha((int) (210 * fade));
      c.drawCircle(cx, cy, r1, ring1Paint);

      // 3. Crisp rotating dark-blue gradient rim hugging the button
      SweepGradient sg = new SweepGradient(cx, cy, DEEP_BLUE_COLORS, null);
      float deg = ((SystemClock.uptimeMillis() % 2000L) / 2000f) * 360f;
      mat.setRotate(deg, cx, cy);
      sg.setLocalMatrix(mat);
      rimPaint.setShader(sg);
      rimPaint.setAlpha((int) (240 * fade));
      c.drawCircle(cx, cy, baseR + AndroidUtilities.dp(1.5f) + smoothLvl * AndroidUtilities.dp(5), rimPaint);

      postInvalidateDelayed(25L);
    }
  }

  private static class InputGlowOverlay extends View {
    private final ViewGroup enterView;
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
      rimPaint.setStyle(Paint.Style.STROKE);
      rimPaint.setStrokeWidth(AndroidUtilities.dpf2(1.5f));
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
        grad = new SweepGradient(cx, cy, DEEP_BLUE_COLORS, null);
      }

      boolean focused = cachedEt.hasFocus() || (cachedEt.getText() != null && cachedEt.getText().length() > 0);
      boolean dark = Theme.isCurrentThemeDark();
      float deg = ((SystemClock.uptimeMillis() % 4500L) / 4500f) * 360f;
      mat.setRotate(deg, cx, cy);
      grad.setLocalMatrix(mat);

      rimPaint.setShader(grad);
      rimPaint.setAlpha(focused ? (dark ? 220 : 185) : (dark ? 95 : 70));
      c.drawRoundRect(rf, rad, rad, rimPaint);

      postInvalidateDelayed(focused ? 33L : 66L);
    }
  }

  // ===== 3. CRISP DARK-BLUE PERIMETER LINE ON INCOMING / OUTGOING MESSAGE =====

  private static ViewGroup getLiveDecorRoot() {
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

  public static void onUpdates(int a, ArrayList<TLRPC.Update> ups) {
    if (ups == null || !DrgPluginManager.startupUiReady) return;
    if (a != UserConfig.selectedAccount && !DrgPluginManager.isAccountEffectivelyActive(a)) return;
    try {
      for (int i = 0; i < ups.size(); i++) {
        TLRPC.Update u = ups.get(i);
        if (u == null) continue;
        String cn = u.getClass().getSimpleName();
        if (cn.contains("updateNewMessage") || cn.contains("updateNewChannelMessage") || cn.contains("updateNewScheduledMessage")) {
          Object mo = u.getClass().getField("message").get(u);
          if (mo instanceof TLRPC.Message && !((TLRPC.Message) mo).out) {
            triggerEdgeGlow(0);
            return;
          }
        }
      }
    } catch (Throwable ignored) {}
  }

  public static void onInterfaceMessages(int a, ArrayList<MessageObject> msgs) {
    if (msgs == null || msgs.isEmpty() || !DrgPluginManager.startupUiReady) return;
    if (a != UserConfig.selectedAccount && !DrgPluginManager.isAccountEffectivelyActive(a)) return;
    try {
      int nowSec = 0;
      try { nowSec = ConnectionsManager.getInstance(a).getCurrentTime(); } catch (Throwable ignored) {}
      if (nowSec <= 0) nowSec = (int) (System.currentTimeMillis() / 1000L);
      for (int i = 0; i < msgs.size(); i++) {
        MessageObject mo = msgs.get(i);
        if (mo == null || mo.isOut() || mo.isSending() || mo.messageOwner == null) continue;
        if (Math.abs(nowSec - mo.messageOwner.date) <= 90) {
          triggerEdgeGlow(0);
          return;
        }
      }
    } catch (Throwable ignored) {}
  }

  public static void onNotification(int a) {
    if (!DrgPluginManager.startupUiReady) return;
    if (a != UserConfig.selectedAccount && !DrgPluginManager.isAccountEffectivelyActive(a)) return;
    triggerEdgeGlow(0);
  }

  public static void triggerEdgeGlow(final int mode) {
    long now = SystemClock.uptimeMillis();
    if (now - lastEdgeTriggerMs < 65L) return;
    lastEdgeTriggerMs = now;

    DrgPluginManager.H.post(() -> {
      try {
        ViewGroup vg = getLiveDecorRoot();
        if (vg == null) return;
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
        gv.pulse(mode);
      } catch (Throwable ignored) {}
    });
  }

  private static class EdgeLineView extends View {
    private long pulseStartMs = 0L;
    private long durationMs = 1150L;
    private boolean active = false;
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mat = new Matrix();
    private final RectF rf = new RectF();
    private SweepGradient grad;
    private int lastW = -1, lastH = -1;

    EdgeLineView(Context ctx) {
      super(ctx);
      glowPaint.setStyle(Paint.Style.STROKE);
      glowPaint.setStrokeWidth(AndroidUtilities.dpf2(6.5f));
      linePaint.setStyle(Paint.Style.STROKE);
      linePaint.setStrokeWidth(AndroidUtilities.dpf2(2.8f));
    }

    void pulse(int mode) {
      pulseStartMs = SystemClock.uptimeMillis();
      durationMs = (mode == 0) ? 1150L : 800L;
      active = true;
      if (getVisibility() != View.VISIBLE) setVisibility(View.VISIBLE);
      invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
      if (!active) return;
      int w = getWidth(), h = getHeight();
      if (w <= 0 || h <= 0) return;

      long elapsed = SystemClock.uptimeMillis() - pulseStartMs;
      if (elapsed >= durationMs) {
        active = false;
        setVisibility(View.GONE);
        return;
      }

      if (grad == null || w != lastW || h != lastH) {
        lastW = w; lastH = h;
        grad = new SweepGradient(w * 0.5f, h * 0.5f, DEEP_BLUE_COLORS, null);
      }

      float env;
      if (elapsed < 90L) {
        env = 0.40f + 0.60f * (elapsed / 90f);
      } else {
        float t = (elapsed - 90f) / (float) Math.max(1L, durationMs - 90L);
        env = (float) Math.pow(Math.max(0f, 1f - t), 1.35);
      }

      float rot = ((SystemClock.uptimeMillis() % 2400L) / 2400f) * 360f;
      mat.setRotate(rot, w * 0.5f, h * 0.5f);
      grad.setLocalMatrix(mat);

      float ins = AndroidUtilities.dpf2(2.0f);
      rf.set(ins, ins, w - ins, h - ins);
      float cornerR = AndroidUtilities.dp(24);

      glowPaint.setShader(grad);
      glowPaint.setAlpha((int) (95 * env));
      c.drawRoundRect(rf, cornerR, cornerR, glowPaint);

      linePaint.setShader(grad);
      linePaint.setAlpha((int) (245 * env));
      c.drawRoundRect(rf, cornerR, cornerR, linePaint);

      if (isAttachedToWindow()) postInvalidateDelayed(20L);
    }
  }

  // ===== 4. SUBTLE DEEP-BLUE GLASS RIM ON POPUP MENUS (DARK THEME) =====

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
