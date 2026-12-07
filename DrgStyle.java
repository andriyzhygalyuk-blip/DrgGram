package org.telegram.messenger;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;
import java.lang.ref.WeakReference;
import java.util.*;

public class DrgStyle {
  private static volatile Typeface tfRegular, tfMedium, tfBold;
  private static volatile boolean fontsLoaded = false;

  private static synchronized void ensureFonts() {
    if (fontsLoaded) return;
    fontsLoaded = true;
    Context c = ApplicationLoader.applicationContext;
    if (c == null) return;
    tfRegular = loadAssetFont(c, "fonts/drg_gs_regular.ttf");
    tfMedium = loadAssetFont(c, "fonts/drg_gs_medium.ttf");
    tfBold = loadAssetFont(c, "fonts/drg_gs_bold.ttf");
  }

  private static Typeface loadAssetFont(Context c, String path) {
    try {
      return Typeface.createFromAsset(c.getAssets(), path);
    } catch (Throwable ignored) {
      return null;
    }
  }

  public static Typeface fontRegular() {
    ensureFonts();
    return tfRegular != null ? tfRegular : Typeface.DEFAULT;
  }

  public static Typeface fontMedium() {
    ensureFonts();
    if (tfMedium != null) return tfMedium;
    if (tfBold != null) return tfBold;
    try { return AndroidUtilities.getTypeface("fonts/rmedium.ttf"); } catch (Throwable ignored) {}
    return Typeface.DEFAULT_BOLD;
  }

  public static Typeface fontBold() {
    ensureFonts();
    if (tfBold != null) return tfBold;
    if (tfMedium != null) return tfMedium;
    try { return AndroidUtilities.bold(); } catch (Throwable ignored) {}
    return Typeface.DEFAULT_BOLD;
  }

  public static Typeface resolveTypeface(String assetPath) {
    if (assetPath == null) return null;
    ensureFonts();
    String l = assetPath.toLowerCase(Locale.US);
    if (l.contains("rbold") || l.contains("bold")) return tfBold != null ? tfBold : tfMedium;
    if (l.contains("rmedium") || l.contains("medium")) return tfMedium != null ? tfMedium : tfBold;
    if (l.contains("rregular") || l.contains("regular")) return tfRegular;
    return null;
  }

  private static int[] shimmerColors() {
    if (Theme.isCurrentThemeDark()) {
      return new int[]{0xFF3B82F6, 0xFF00E5FF, 0xFF60A5FA, 0xFF22D3EE, 0xFF3B82F6};
    } else {
      return new int[]{0xFF1D4ED8, 0xFF0284C7, 0xFF06B6D4, 0xFF2563EB, 0xFF1D4ED8};
    }
  }

  // ===== LEFT-ALIGN "DrgGram" LOGO WITH SEARCH / FOLDER TABS PANEL =====

  private static void alignLogoToPanelLeft(View v) {
    try {
      if (v == null || LocaleController.isRTL || !v.isAttachedToWindow() || v.getWidth() <= 0) return;
      View root = v.getRootView();
      if (!(root instanceof ViewGroup)) return;
      int rootW = root.getWidth();
      if (rootW <= 0) return;

      int[] vLoc = new int[2];
      int[] cLoc = new int[2];
      v.getLocationInWindow(vLoc);
      int vLeft = vLoc[0];
      int vTop = vLoc[1];

      if (vLeft <= 0 || vLeft > AndroidUtilities.dp(34)) return;

      int targetLeft = -1;
      List<View> all = new ArrayList<>();
      collectAll(root, all);
      for (View ch : all) {
        if (ch == null || ch == v || ch.getVisibility() != View.VISIBLE) continue;
        int cw = ch.getWidth(), chH = ch.getHeight();
        if (cw < rootW * 0.72f || cw > rootW * 0.97f) continue;
        if (chH < AndroidUtilities.dp(30) || chH > AndroidUtilities.dp(62)) continue;
        ch.getLocationInWindow(cLoc);
        int dy = cLoc[1] - vTop;
        if (dy > AndroidUtilities.dp(8) && dy < AndroidUtilities.dp(150)) {
          if (cLoc[0] >= AndroidUtilities.dp(6) && cLoc[0] <= AndroidUtilities.dp(20)) {
            targetLeft = cLoc[0];
            break;
          }
        }
      }
      if (targetLeft < 0) targetLeft = AndroidUtilities.dp(12);

      float delta = targetLeft - vLeft;
      if (Math.abs(delta) >= 1.5f) {
        v.setTranslationX(v.getTranslationX() + delta);
      }
    } catch (Throwable ignored) {}
  }

  // ===== ANIMATED BLUE-CYAN SHIMMERING "DrgGram" LOGO DRAWABLE (NEVER STOPS) =====

  public static Drawable makeShimmerLogoDrawable(final float sizeDp, final boolean centerAlign) {
    return new Drawable() {
      private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
      private final Matrix mat = new Matrix();
      private LinearGradient grad;
      private float lastSpan = -1f;
      private boolean lastDark = true;
      private boolean animScheduled = false;
      private long lastAlignMs = 0L;
      private WeakReference<View> cbViewRef = new WeakReference<>(null);

      {
        tp.setColor(0xFFFFFFFF);
        tp.setTypeface(fontBold());
        tp.setFakeBoldText(true);
        tp.setTextSize(AndroidUtilities.dpf2(sizeDp));
        tp.setTextAlign(centerAlign ? Paint.Align.CENTER : Paint.Align.LEFT);
      }

      private final Runnable tick = new Runnable() {
        @Override
        public void run() {
          animScheduled = false;
          Callback cb = getCallback();
          View v = (cb instanceof View) ? (View) cb : cbViewRef.get();
          if (v != null) {
            if (!v.isAttachedToWindow()) return;
            if (v.isShown()) {
              invalidateSelf();
              v.invalidate();
              animScheduled = true;
              DrgPluginManager.H.postDelayed(this, 33L);
            } else {
              animScheduled = true;
              DrgPluginManager.H.postDelayed(this, 250L);
            }
          } else {
            invalidateSelf();
            animScheduled = true;
            DrgPluginManager.H.postDelayed(this, 33L);
          }
        }
      };

      private void ensureShader(float tw) {
        boolean dark = Theme.isCurrentThemeDark();
        float span = Math.max(AndroidUtilities.dp(120), tw * 2.2f);
        if (grad == null || Math.abs(span - lastSpan) > 2f || dark != lastDark) {
          lastSpan = span;
          lastDark = dark;
          grad = new LinearGradient(0f, 0f, span, 0f, shimmerColors(), null, Shader.TileMode.REPEAT);
        }
        float phase = ((SystemClock.uptimeMillis() % 3400L) / 3400f) * span;
        mat.setTranslate(phase, 0f);
        grad.setLocalMatrix(mat);
        tp.setShader(grad);
      }

      @Override
      public void draw(Canvas c) {
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) return;

        long now = SystemClock.uptimeMillis();
        Callback cb = getCallback();
        if (cb instanceof View) {
          View v = (View) cb;
          cbViewRef = new WeakReference<>(v);
          if (!centerAlign && (lastAlignMs == 0L || now - lastAlignMs > 1500L)) {
            lastAlignMs = now;
            alignLogoToPanelLeft(v);
          }
        }

        float tw = tp.measureText("DrgGram");
        ensureShader(tw);

        Paint.FontMetrics fm = tp.getFontMetrics();
        float y = b.exactCenterY() - (fm.ascent + fm.descent) / 2f;
        float x = centerAlign ? b.exactCenterX() : b.left;

        c.save();
        if (tw > b.width() && tw > 0) {
          float sc = b.width() / tw;
          c.scale(sc, sc, x, b.exactCenterY());
        }
        c.drawText("DrgGram", x, y, tp);
        c.restore();

        if (!animScheduled) {
          animScheduled = true;
          DrgPluginManager.H.postDelayed(tick, 33L);
        }
      }

      @Override public void setAlpha(int a) { tp.setAlpha(a); }
      @Override public void setColorFilter(ColorFilter cf) { /* keep blue-cyan shimmer vivid */ }
      @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
      @Override public int getIntrinsicWidth() { return (int) Math.ceil(tp.measureText("DrgGram")) + AndroidUtilities.dp(4); }
      @Override public int getIntrinsicHeight() { return AndroidUtilities.dp(Math.max(24, (int) (sizeDp + 5))); }
    };
  }

  // ===== INTRO SCREEN: ANIMATED LOGO CONTOUR LINES + SHIMMERING "DrgGram" =====

  private static void collectAll(View v, List<View> out) {
    if (v == null) return;
    out.add(v);
    if (v instanceof ViewGroup) {
      ViewGroup vg = (ViewGroup) v;
      for (int i = 0; i < vg.getChildCount(); i++) collectAll(vg.getChildAt(i), out);
    }
  }

  private static FrameLayout findNonScrollFrame(View root) {
    if (root == null) return null;
    if (root instanceof FrameLayout && !(root instanceof ScrollView) && !(root instanceof HorizontalScrollView)) {
      return (FrameLayout) root;
    }
    if (root instanceof ViewGroup) {
      ViewGroup vg = (ViewGroup) root;
      for (int i = 0; i < vg.getChildCount(); i++) {
        View ch = vg.getChildAt(i);
        if (ch instanceof FrameLayout && !(ch instanceof ScrollView) && !(ch instanceof HorizontalScrollView)) {
          return (FrameLayout) ch;
        }
      }
    }
    return null;
  }

  private static void attachLogoContour(final View root) {
    try {
      if (root == null) return;
      final FrameLayout host = findNonScrollFrame(root);
      if (host == null) return;
      final View logoView = root.findViewWithTag("drg_intro_logo");
      if (logoView == null) return;

      View existing = host.findViewWithTag("drg_intro_logo_contour");
      if (existing instanceof LogoContourView) {
        ((LogoContourView) existing).setLogoView(logoView);
        existing.bringToFront();
        return;
      }
      if (existing != null) host.removeView(existing);

      LogoContourView contour = new LogoContourView(host.getContext(), logoView);
      contour.setTag("drg_intro_logo_contour");
      contour.setClickable(false);
      contour.setFocusable(false);
      host.addView(contour, new FrameLayout.LayoutParams(-1, -1));
      contour.bringToFront();
    } catch (Throwable ignored) {}
  }

  private static class LogoContourView extends View {
    private View logoView;
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line1Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line2Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf1 = new RectF();
    private final RectF rf2 = new RectF();
    private final Matrix mat1 = new Matrix();
    private final Matrix mat2 = new Matrix();
    private final int[] myLoc = new int[2], logoLoc = new int[2];
    private SweepGradient grad1, grad2;
    private float lastCx = -1f, lastCy = -1f;

    LogoContourView(Context ctx, View logoView) {
      super(ctx);
      this.logoView = logoView;
      glowPaint.setStyle(Paint.Style.STROKE);
      glowPaint.setStrokeWidth(AndroidUtilities.dpf2(5.5f));
      line1Paint.setStyle(Paint.Style.STROKE);
      line1Paint.setStrokeWidth(AndroidUtilities.dpf2(2.4f));
      line2Paint.setStyle(Paint.Style.STROKE);
      line2Paint.setStrokeWidth(AndroidUtilities.dpf2(1.4f));
    }

    void setLogoView(View lv) {
      if (lv != null) this.logoView = lv;
    }

    @Override
    protected void onDraw(Canvas c) {
      if (!isAttachedToWindow() || logoView == null || !logoView.isAttachedToWindow() || !logoView.isShown()) {
        if (isAttachedToWindow()) postInvalidateDelayed(120L);
        return;
      }
      int lw = logoView.getWidth(), lh = logoView.getHeight();
      if (lw <= 0 || lh <= 0) {
        postInvalidateDelayed(50L);
        return;
      }

      getLocationInWindow(myLoc);
      logoView.getLocationInWindow(logoLoc);
      float x = logoLoc[0] - myLoc[0];
      float y = logoLoc[1] - myLoc[1];

      float s = Math.min(lw, lh);
      float ox = x + (lw - s) * 0.5f;
      float oy = y + (lh - s) * 0.5f;

      float baseInset = s * (16f / 432f);
      float baseRadius = s * (96f / 432f);

      rf1.set(ox + baseInset, oy + baseInset, ox + s - baseInset, oy + s - baseInset);
      float expand = AndroidUtilities.dpf2(4.5f);
      rf2.set(rf1.left - expand, rf1.top - expand, rf1.right + expand, rf1.bottom + expand);
      float r2 = baseRadius + expand;

      float cx = rf1.centerX(), cy = rf1.centerY();
      if (grad1 == null || grad2 == null || Math.abs(cx - lastCx) > 2f || Math.abs(cy - lastCy) > 2f) {
        lastCx = cx;
        lastCy = cy;
        grad1 = new SweepGradient(cx, cy, DrgEffects.DEEP_BLUE_COLORS, null);
        grad2 = new SweepGradient(cx, cy, DrgEffects.DEEP_BLUE_COLORS, null);
      }

      long now = SystemClock.uptimeMillis();
      float deg1 = ((now % 3200L) / 3200f) * 360f;
      float deg2 = 360f - ((now % 4600L) / 4600f) * 360f;
      mat1.setRotate(deg1, cx, cy);
      mat2.setRotate(deg2, cx, cy);
      grad1.setLocalMatrix(mat1);
      grad2.setLocalMatrix(mat2);

      glowPaint.setShader(grad1);
      glowPaint.setAlpha(75);
      c.drawRoundRect(rf1, baseRadius, baseRadius, glowPaint);

      line1Paint.setShader(grad1);
      line1Paint.setAlpha(235);
      c.drawRoundRect(rf1, baseRadius, baseRadius, line1Paint);

      line2Paint.setShader(grad2);
      line2Paint.setAlpha(155);
      c.drawRoundRect(rf2, r2, r2, line2Paint);

      postInvalidateDelayed(25L);
    }
  }

  public static void attachIntroAuraAndTitle(final View root) {
    try {
      if (root == null) return;
      View oldAura = root.findViewWithTag("drg_intro_aura");
      if (oldAura != null && oldAura.getParent() instanceof ViewGroup) {
        ((ViewGroup) oldAura.getParent()).removeView(oldAura);
      }

      attachLogoContour(root);
      root.post(() -> attachLogoContour(root));

      List<View> all = new ArrayList<>();
      collectAll(root, all);
      for (View v : all) {
        if (!(v instanceof TextView)) continue;
        final TextView tv = (TextView) v;
        CharSequence cs = tv.getText();
        String s = cs != null ? cs.toString().trim() : "";
        if ("DrgGram".equals(s)) {
          tv.setTypeface(fontBold());
          tv.getPaint().setFakeBoldText(true);
          if (!Boolean.TRUE.equals(tv.getTag(0x7F000021))) {
            tv.setTag(0x7F000021, Boolean.TRUE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 29f);
            final Matrix m = new Matrix();
            DrgPluginManager.H.post(new Runnable() {
              @Override
              public void run() {
                try {
                  if (!tv.isAttachedToWindow()) {
                    tv.setTag(0x7F000021, null);
                    return;
                  }
                  float tw = tv.getPaint().measureText("DrgGram");
                  float span = Math.max(AndroidUtilities.dp(140), tw * 2.1f);
                  LinearGradient lg = new LinearGradient(0f, 0f, span, 0f, shimmerColors(), null, Shader.TileMode.REPEAT);
                  float phase = ((SystemClock.uptimeMillis() % 3400L) / 3400f) * span;
                  m.setTranslate(phase, 0f);
                  lg.setLocalMatrix(m);
                  tv.getPaint().setShader(lg);
                  tv.invalidate();
                  DrgPluginManager.H.postDelayed(this, 33L);
                } catch (Throwable ignored) {
                  tv.setTag(0x7F000021, null);
                }
              }
            });
          }
        } else if (!"drg_td_lbl".equals(tv.getTag())) {
          if (!Boolean.TRUE.equals(tv.getTag(0x7F000022))) {
            tv.setTag(0x7F000022, Boolean.TRUE);
            Typeface cur = tv.getTypeface();
            boolean isBold = cur != null && cur.isBold();
            tv.setTypeface(isBold ? fontMedium() : fontRegular());
          }
        }
      }
    } catch (Throwable ignored) {}
  }

  // ===== SEAMLESS TOP AURORA GLOW BEHIND HEADER (INDEX 0, DITHERED, ZERO LINE IN SEARCH BAR) =====

  public static void attachDialogsHeaderGlow(final View root) {
    try {
      if (!(root instanceof FrameLayout) || root instanceof ScrollView) return;
      final FrameLayout fl = (FrameLayout) root;
      int targetH = AndroidUtilities.dp(280);
      View ex = fl.findViewWithTag("drg_dialogs_glow");
      boolean dark = Theme.isCurrentThemeDark();
      if (ex != null) {
        if (ex.getLayoutParams() != null && ex.getLayoutParams().height != targetH) {
          ex.getLayoutParams().height = targetH;
          ex.requestLayout();
        }
        if (fl.indexOfChild(ex) > 0) {
          fl.removeView(ex);
          fl.addView(ex, 0, new FrameLayout.LayoutParams(-1, targetH, Gravity.TOP));
        }
        ex.setVisibility(dark ? View.VISIBLE : View.GONE);
        return;
      }
      View glow = new View(fl.getContext()) {
        private final Paint pLin = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint pRad = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Matrix mat = new Matrix();
        private LinearGradient lin;
        private RadialGradient rad;
        private int lastW = -1, lastH = -1;

        @Override
        protected void onDraw(Canvas c) {
          if (!Theme.isCurrentThemeDark()) return;
          int w = getWidth(), h = getHeight();
          if (w <= 0 || h <= 0) return;

          if (lin == null || rad == null || w != lastW || h != lastH) {
            lastW = w;
            lastH = h;
            lin = new LinearGradient(0f, 0f, 0f, h,
                new int[]{0x1C1D4ED8, 0x131942B8, 0x0A0E7490, 0x040A4C66, 0x01052436, 0x00000000},
                new float[]{0f, 0.22f, 0.48f, 0.72f, 0.88f, 1f}, Shader.TileMode.CLAMP);
            rad = new RadialGradient(0f, 0f, 1f,
                new int[]{0x1A2563EB, 0x100891B2, 0x0600D2FF, 0x02006B8F, 0x00000000},
                new float[]{0f, 0.30f, 0.58f, 0.80f, 1f}, Shader.TileMode.CLAMP);
            mat.setScale(w * 0.75f, h * 0.86f);
            mat.postTranslate(w * 0.28f, 0f);
            rad.setLocalMatrix(mat);
            pLin.setShader(lin);
            pRad.setShader(rad);
          }

          c.drawRect(0, 0, w, h, pLin);
          c.drawRect(0, 0, w, h, pRad);
        }
      };
      glow.setTag("drg_dialogs_glow");
      glow.setClickable(false);
      glow.setFocusable(false);
      glow.setVisibility(dark ? View.VISIBLE : View.GONE);
      fl.addView(glow, 0, new FrameLayout.LayoutParams(-1, targetH, Gravity.TOP));
    } catch (Throwable ignored) {}
  }

  // ===== GEMINI EXPRESSIVE PROFILE BADGE (FIXED AT TOP ABOVE PHOTO, PHONE & FOLD SAFE) =====

  private static final class ProfileBadgeView extends FrameLayout {
    private final TextView labelTv;
    private long copyWaveStart = 0L;
    private boolean copyWaveActive = false;
    private boolean waveTickScheduled = false;
    private boolean wantShow = false;
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path clipPath = new Path();

    private final Runnable waveTick = new Runnable() {
      @Override public void run() {
        waveTickScheduled = false;
        if (!copyWaveActive || !isAttachedToWindow()) return;
        invalidate();
        waveTickScheduled = true;
        postDelayed(this, 20L);
      }
    };

    ProfileBadgeView(Context ctx) {
      super(ctx);
      bgPaint.setStyle(Paint.Style.FILL);
      wavePaint.setStyle(Paint.Style.FILL);
      rimPaint.setStyle(Paint.Style.STROKE);
      rimPaint.setStrokeWidth(AndroidUtilities.dpf2(1.0f));

      labelTv = new TextView(ctx);
      labelTv.setTextColor(0xFFFFFFFF);
      labelTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.0f);
      labelTv.setTypeface(fontMedium());
      labelTv.setSingleLine(true);
      labelTv.setMaxLines(1);
      labelTv.setEllipsize(TextUtils.TruncateAt.END);
      labelTv.setGravity(Gravity.CENTER);
      labelTv.setPadding(AndroidUtilities.dp(11), AndroidUtilities.dp(3), AndroidUtilities.dp(11), AndroidUtilities.dp(3));
      addView(labelTv, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

      setBackground(new Drawable() {
        @Override public void draw(Canvas c) {
          Rect b = getBounds();
          int w = b.width(), h = b.height();
          if (w <= 0 || h <= 0) return;
          float ins = AndroidUtilities.dpf2(0.6f);
          rf.set(b.left + ins, b.top + ins, b.right - ins, b.bottom - ins);
          float rad = rf.height() * 0.5f;

          bgPaint.setShader(new LinearGradient(rf.left, rf.top, rf.right, rf.bottom,
              new int[]{0xF20A1736, 0xF513295D, 0xF20B1D47}, null, Shader.TileMode.CLAMP));
          c.drawRoundRect(rf, rad, rad, bgPaint);

          if (copyWaveActive) {
            long el = SystemClock.uptimeMillis() - copyWaveStart;
            if (el >= 580L) {
              copyWaveActive = false;
            } else {
              float pr = el / 580f;
              clipPath.reset();
              clipPath.addRoundRect(rf, rad, rad, Path.Direction.CW);
              c.save();
              c.clipPath(clipPath);
              float ww = rf.width() * 0.55f;
              float wx = rf.left - ww + (rf.width() + ww * 2f) * pr;
              wavePaint.setShader(new LinearGradient(wx, 0f, wx + ww, 0f,
                  new int[]{0x0038BDF8, 0x8838BDF8, 0xAA93C5FD, 0x0038BDF8}, null, Shader.TileMode.CLAMP));
              c.drawRect(wx, rf.top, wx + ww, rf.bottom, wavePaint);
              c.restore();
              if (!waveTickScheduled && isAttachedToWindow()) {
                waveTickScheduled = true;
                postDelayed(waveTick, 20L);
              }
            }
          }

          rimPaint.setShader(new LinearGradient(rf.left, rf.top, rf.right, rf.bottom,
              new int[]{0x9060A5FA, 0x443B82F6, 0x7738BDF8}, null, Shader.TileMode.CLAMP));
          c.drawRoundRect(rf, rad, rad, rimPaint);
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
      });

      if (Build.VERSION.SDK_INT >= 21) setElevation(AndroidUtilities.dp(8));
    }

    void setBadgeText(String s) { labelTv.setText(s); }

    void setShownSmooth(boolean show) {
      setClickable(show);
      if (show == wantShow) return;
      wantShow = show;
      animate().cancel();
      animate().alpha(show ? 1f : 0f).setDuration(show ? 130L : 80L).start();
    }

    void triggerCopyWave() {
      copyWaveStart = SystemClock.uptimeMillis();
      copyWaveActive = true;
      invalidate();
    }
  }

  private static int findProfileAvatarTop(View v, View ignoreBadge, int[] rootLoc, int rw) {
    if (v == null || v == ignoreBadge || v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.08f) return -1;
    String cn = v.getClass().getSimpleName();
    if (cn.contains("ActionBar")) return -1;
    int rawW = v.getWidth(), rawH = v.getHeight();
    if (rawW <= 0 || rawH <= 0) return -1;
    int w = Math.round(rawW * Math.abs(v.getScaleX()));
    int h = Math.round(rawH * Math.abs(v.getScaleY()));
    int[] vl = new int[2];
    v.getLocationInWindow(vl);
    int l = vl[0] - rootLoc[0], t = vl[1] - rootLoc[1], r = l + w;
    if (t > AndroidUtilities.dp(240)) return -1;
    if ((v instanceof BackupImageView || cn.contains("Avatar"))
        && w >= AndroidUtilities.dp(40) && w <= AndroidUtilities.dp(180)
        && h >= AndroidUtilities.dp(40) && h <= AndroidUtilities.dp(180)) {
      if (Math.abs((l + r) * 0.5f - rw * 0.5f) < rw * 0.28f) return t;
      return -1;
    }
    int best = -1;
    if (v instanceof ViewGroup) {
      ViewGroup vg = (ViewGroup) v;
      for (int i = 0; i < vg.getChildCount(); i++) {
        int c = findProfileAvatarTop(vg.getChildAt(i), ignoreBadge, rootLoc, rw);
        if (c >= 0 && (best < 0 || c < best)) best = c;
      }
    }
    return best;
  }

  private static void layoutProfileBadgeAbovePhoto(ViewGroup root, ProfileBadgeView tv) {
    try {
      if (root == null || tv == null || !root.isAttachedToWindow() || !tv.isAttachedToWindow()) return;
      int rw = root.getWidth(), rh = root.getHeight();
      if (rw <= 0 || rh <= 0) return;

      int bw = tv.getWidth() > 0 ? tv.getWidth() : tv.getMeasuredWidth();
      int bh = tv.getHeight() > 0 ? tv.getHeight() : tv.getMeasuredHeight();
      if (bw <= 0 || bh <= 0) {
        tv.measure(View.MeasureSpec.makeMeasureSpec(rw, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(36), View.MeasureSpec.AT_MOST));
        bw = tv.getMeasuredWidth();
        bh = tv.getMeasuredHeight();
      }
      if (bw <= 0 || bh <= 0) return;

      int[] rootLoc = new int[2];
      root.getLocationInWindow(rootLoc);
      int avTop = findProfileAvatarTop(root, tv, rootLoc, rw);

      // Modal sheets on Z Fold start below status bar (rootLoc[1] > 12dp), so local statusBar offset is 0 there
      int sb = AndroidUtilities.statusBarHeight > 0 ? AndroidUtilities.statusBarHeight : AndroidUtilities.dp(28);
      int localSb = (rootLoc[1] > AndroidUtilities.dp(12)) ? 0 : sb;
      int minTop = localSb + AndroidUtilities.dp(2);

      if (avTop >= minTop + bh + AndroidUtilities.dp(2)) {
        float maxAbovePhoto = avTop - bh - AndroidUtilities.dp(3.5f);
        float preferredY = localSb + AndroidUtilities.dp(10);
        float targetY = Math.max(minTop, Math.min(preferredY, maxAbovePhoto));
        float targetX = Math.max(AndroidUtilities.dp(56), Math.min(rw - bw - AndroidUtilities.dp(56), (rw - bw) * 0.5f));
        float dx = targetX - tv.getLeft();
        float dy = targetY - tv.getTop();
        if (Math.abs(tv.getTranslationX() - dx) > 1f) tv.setTranslationX(dx);
        if (Math.abs(tv.getTranslationY() - dy) > 1f) tv.setTranslationY(dy);
        tv.setShownSmooth(true);
        tv.bringToFront();
      } else {
        tv.setShownSmooth(false);
      }
    } catch (Throwable ignored) {}
  }

  public static void attachProfileBadge(final View root, final int a, final long rawUid) {
    if (!(root instanceof ViewGroup)) return;
    DrgPluginManager.H.post(() -> {
      try {
        long uid = rawUid != 0 ? rawUid : UserConfig.getInstance(a).getClientUserId();
        if (uid <= 0) return;
        final ViewGroup vg = (ViewGroup) root;
        View existing = vg.findViewWithTag("drg_prof_badge");
        if (existing instanceof ProfileBadgeView) {
          layoutProfileBadgeAbovePhoto(vg, (ProfileBadgeView) existing);
          return;
        }
        if (existing != null) vg.removeView(existing);

        final long fUid = uid;
        final String baseLabel = DrgPluginManager.getProfileBadge(a, uid);
        final ProfileBadgeView tv = new ProfileBadgeView(vg.getContext());
        tv.setTag("drg_prof_badge");
        tv.setBadgeText(baseLabel);
        tv.setAlpha(0f);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = 0;
        lp.topMargin = 0;

        final Runnable[] restoreTxt = {null};
        tv.setOnClickListener(v -> {
          if (tv.getAlpha() < 0.5f) return;
          AndroidUtilities.addToClipboard(String.valueOf(fUid));
          tv.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
          tv.triggerCopyWave();
          tv.setBadgeText("✓ " + DrgPluginManager.tr("Скопійовано", "Скопировано", "Copied") + " (" + fUid + ")");
          layoutProfileBadgeAbovePhoto(vg, tv);
          if (restoreTxt[0] != null) DrgPluginManager.H.removeCallbacks(restoreTxt[0]);
          restoreTxt[0] = () -> {
            try {
              if (tv.isAttachedToWindow()) {
                tv.setBadgeText(baseLabel);
                layoutProfileBadgeAbovePhoto(vg, tv);
              }
            } catch (Throwable ignored) {}
          };
          DrgPluginManager.H.postDelayed(restoreTxt[0], 1400L);
        });

        vg.addView(tv, lp);
        vg.post(() -> layoutProfileBadgeAbovePhoto(vg, tv));
        DrgPluginManager.H.postDelayed(() -> layoutProfileBadgeAbovePhoto(vg, tv), 160L);
        vg.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> vg.post(() -> layoutProfileBadgeAbovePhoto(vg, tv)));

        final ViewTreeObserver vto = vg.getViewTreeObserver();
        if (vto != null && vto.isAlive()) {
          vto.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
              if (!tv.isAttachedToWindow()) {
                ViewTreeObserver cur = vg.getViewTreeObserver();
                if (cur != null && cur.isAlive()) cur.removeOnPreDrawListener(this);
                return true;
              }
              layoutProfileBadgeAbovePhoto(vg, tv);
              return true;
            }
          });
        }
      } catch (Throwable ignored) {}
    });
  }
}
