package org.telegram.messenger;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import org.telegram.ui.ActionBar.Theme;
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

  // ===== ANIMATED BLUE-CYAN SHIMMERING "DrgGram" LOGO DRAWABLE =====

  public static Drawable makeShimmerLogoDrawable(final float sizeDp, final boolean centerAlign) {
    return new Drawable() {
      private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
      private final Matrix mat = new Matrix();
      private LinearGradient grad;
      private float lastSpan = -1f;
      private boolean lastDark = true;
      private boolean animScheduled = false;
      private long lastDrawMs = 0L;

      {
        tp.setColor(0xFFFFFFFF);
        tp.setTypeface(fontBold());
        tp.setFakeBoldText(true);
        tp.setTextSize(AndroidUtilities.dpf2(sizeDp));
        tp.setTextAlign(centerAlign ? Paint.Align.CENTER : Paint.Align.LEFT);
      }

      private final Runnable tick = () -> {
        animScheduled = false;
        if (SystemClock.uptimeMillis() - lastDrawMs < 250L) {
          invalidateSelf();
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
        lastDrawMs = SystemClock.uptimeMillis();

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

  // ===== INTRO SCREEN: BREATHING BLUE-CYAN AURA + BOLD GOOGLE SANS SHIMMERING "DrgGram" =====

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

  public static void attachIntroAuraAndTitle(final View root) {
    try {
      if (root == null) return;
      FrameLayout host = findNonScrollFrame(root);
      if (host != null && host.findViewWithTag("drg_intro_aura") == null) {
        final View aura = new View(host.getContext()) {
          private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
          @Override
          protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            boolean dark = Theme.isCurrentThemeDark();
            float t = (float) ((SystemClock.uptimeMillis() % 4800L) / 4800.0 * Math.PI * 2.0);
            float pulse = 0.88f + 0.12f * (float) Math.sin(t);
            float dx = AndroidUtilities.dp(18) * (float) Math.cos(t);
            float dy = AndroidUtilities.dp(10) * (float) Math.sin(t * 0.7f);
            float cx = w * 0.5f + dx;
            float cy = h * 0.30f + dy;
            float rad = Math.min(w, h) * 0.52f * pulse;
            int c1 = dark ? 0x3A2563EB : 0x222563EB;
            int c2 = dark ? 0x2400D2FF : 0x1600B4D8;
            p.setShader(new RadialGradient(cx, cy, Math.max(1f, rad), new int[]{c1, c2, 0x00000000}, new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, rad, p);
            if (isAttachedToWindow()) postInvalidateDelayed(33L);
          }
        };
        aura.setTag("drg_intro_aura");
        aura.setClickable(false);
        aura.setFocusable(false);
        host.addView(aura, 0, new FrameLayout.LayoutParams(-1, -1));
      }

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

  // ===== SUBTLE TOP AURORA GLOW ABOVE CHATS (DARK THEME) =====

  public static void attachDialogsHeaderGlow(final View root) {
    try {
      if (!(root instanceof FrameLayout) || root instanceof ScrollView) return;
      final FrameLayout fl = (FrameLayout) root;
      View ex = fl.findViewWithTag("drg_dialogs_glow");
      boolean dark = Theme.isCurrentThemeDark();
      if (ex != null) {
        ex.setVisibility(dark ? View.VISIBLE : View.GONE);
        return;
      }
      View glow = new View(fl.getContext()) {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override
        protected void onDraw(Canvas c) {
          if (!Theme.isCurrentThemeDark()) return;
          int w = getWidth(), h = getHeight();
          if (w <= 0 || h <= 0) return;
          p.setShader(new RadialGradient(w * 0.35f, -h * 0.25f, Math.max(w * 0.75f, h * 1.3f),
              new int[]{0x262563EB, 0x1400D2FF, 0x00000000},
              new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
          c.drawRect(0, 0, w, h, p);
        }
      };
      glow.setTag("drg_dialogs_glow");
      glow.setClickable(false);
      glow.setFocusable(false);
      glow.setVisibility(dark ? View.VISIBLE : View.GONE);
      fl.addView(glow, new FrameLayout.LayoutParams(-1, AndroidUtilities.dp(120), Gravity.TOP));
    } catch (Throwable ignored) {}
  }
}
