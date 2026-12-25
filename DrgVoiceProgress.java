package org.telegram.messenger;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.LaunchActivity;
import java.lang.ref.WeakReference;

/**
 * Compact centered floating progress popup styled like Telegram's forward/action sheet,
 * framed with the shimmering neon border from the My Profile accounts card
 * (DrgEffects.DEEP_BLUE_COLORS SweepGradient) and a frosted glass backdrop behind the percentage.
 */
public class DrgVoiceProgress {
  private static final int CARD_RADIUS_DP = 20;
  private static volatile WeakReference<OverlayRoot> activeRef = new WeakReference<>(null);

  public static void show(final Context ctx, final String title, final String subtitle, final Runnable onCancel) {
    DrgPluginManager.H.post(() -> {
      try {
        Activity act = resolveActivity(ctx);
        if (act == null || act.isFinishing()) return;
        ViewGroup decor = (ViewGroup) act.getWindow().getDecorView();
        if (decor == null) return;

        dismissImmediate();

        OverlayRoot root = new OverlayRoot(act, title, subtitle, onCancel);
        decor.addView(root, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        root.setAlpha(0f);
        root.cardShell.setScaleX(0.92f);
        root.cardShell.setScaleY(0.92f);
        root.animate().alpha(1f).setDuration(160L).start();
        root.cardShell.animate().scaleX(1f).scaleY(1f).setDuration(180L).start();
        activeRef = new WeakReference<>(root);
      } catch (Throwable ignored) {}
    });
  }

  public static void update(final int percent, final String subtitle) {
    final int clamped = Math.max(0, Math.min(100, percent));
    DrgPluginManager.H.post(() -> {
      OverlayRoot root = activeRef.get();
      if (root != null) {
        root.updateProgress(clamped, subtitle);
      }
    });
  }

  public static void dismiss() {
    DrgPluginManager.H.post(() -> {
      OverlayRoot root = activeRef.get();
      if (root != null) {
        activeRef = new WeakReference<>(null);
        root.releaseAndRemove(true);
      }
    });
  }

  private static void dismissImmediate() {
    OverlayRoot root = activeRef.get();
    if (root != null) {
      activeRef = new WeakReference<>(null);
      root.releaseAndRemove(false);
    }
  }

  private static Activity resolveActivity(Context ctx) {
    if (ctx instanceof Activity && !((Activity) ctx).isFinishing()) return (Activity) ctx;
    if (LaunchActivity.instance != null && !LaunchActivity.instance.isFinishing()) {
      return LaunchActivity.instance;
    }
    return null;
  }

  private static final class OverlayRoot extends FrameLayout {
    final NeonCardShell cardShell;
    private final TextView pctTv;
    private final TextView subTv;
    private final NeonBarView barView;
    private boolean removed = false;

    OverlayRoot(Context ctx, String title, String subtitle, final Runnable onCancel) {
      super(ctx);
      setClickable(true);
      setFocusable(true);
      // Soft dark dim like Telegram's forward/action popup (keeps chat readable behind)
      setBackgroundColor(0x66000000);

      cardShell = new NeonCardShell(ctx);
      cardShell.setOrientation(LinearLayout.VERTICAL);
      cardShell.setGravity(Gravity.CENTER_HORIZONTAL);
      cardShell.setPadding(
          AndroidUtilities.dp(20),
          AndroidUtilities.dp(18),
          AndroidUtilities.dp(20),
          AndroidUtilities.dp(16)
      );

      // Title (clean 2-line wrap, never clipped under status bar!)
      TextView titleTv = new TextView(ctx);
      titleTv.setText(title != null ? title : DrgLang.get("vai_processing"));
      titleTv.setTextColor(0xFFFFFFFF);
      titleTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
      titleTv.setTypeface(Typeface.DEFAULT_BOLD);
      titleTv.setGravity(Gravity.CENTER);
      titleTv.setMaxLines(2);
      titleTv.setEllipsize(TextUtils.TruncateAt.END);
      cardShell.addView(titleTv, new LinearLayout.LayoutParams(-1, -2));

      // Frosted glass pill behind the percentage number
      FrameLayout pctBadge = new FrameLayout(ctx);
      GradientDrawable badgeBg = new GradientDrawable(
          GradientDrawable.Orientation.TL_BR,
          new int[]{0x422563EB, 0x2E0EA5E9, 0x381E293B}
      );
      badgeBg.setCornerRadius(AndroidUtilities.dpf2(16f));
      badgeBg.setStroke(Math.max(1, AndroidUtilities.dp(1)), 0x6660A5FA);
      pctBadge.setBackground(badgeBg);
      pctBadge.setPadding(
          AndroidUtilities.dp(22),
          AndroidUtilities.dp(6),
          AndroidUtilities.dp(22),
          AndroidUtilities.dp(6)
      );

      pctTv = new TextView(ctx);
      pctTv.setText("0%");
      pctTv.setTextColor(0xFF7CC4FF);
      pctTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 26f);
      pctTv.setTypeface(Typeface.DEFAULT_BOLD);
      pctTv.setGravity(Gravity.CENTER);
      pctBadge.addView(pctTv, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

      LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(-2, -2);
      pblp.topMargin = AndroidUtilities.dp(12);
      cardShell.addView(pctBadge, pblp);

      // Neon gradient progress bar
      barView = new NeonBarView(ctx);
      LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(9));
      blp.topMargin = AndroidUtilities.dp(14);
      cardShell.addView(barView, blp);

      // Subtitle (seconds / MB progress)
      subTv = new TextView(ctx);
      subTv.setText(subtitle != null ? subtitle : "");
      subTv.setTextColor(0xCCE2E8F0);
      subTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
      subTv.setSingleLine(true);
      subTv.setEllipsize(TextUtils.TruncateAt.END);
      subTv.setGravity(Gravity.CENTER);
      LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
      slp.topMargin = AndroidUtilities.dp(9);
      cardShell.addView(subTv, slp);

      if (onCancel != null) {
        TextView cancelTv = new TextView(ctx);
        cancelTv.setText(DrgLang.get("vai_cancel"));
        cancelTv.setTextColor(0xFF93C5FD);
        cancelTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        cancelTv.setTypeface(Typeface.DEFAULT_BOLD);
        cancelTv.setGravity(Gravity.CENTER);
        cancelTv.setPadding(
            AndroidUtilities.dp(20),
            AndroidUtilities.dp(7),
            AndroidUtilities.dp(20),
            AndroidUtilities.dp(7)
        );
        GradientDrawable cbg = new GradientDrawable();
        cbg.setCornerRadius(AndroidUtilities.dpf2(12f));
        cbg.setColor(0x243B82F6);
        cbg.setStroke(Math.max(1, AndroidUtilities.dp(1)), 0x5060A5FA);
        cancelTv.setBackground(cbg);
        cancelTv.setOnClickListener(v -> {
          try { onCancel.run(); } catch (Throwable ignored) {}
          dismiss();
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.topMargin = AndroidUtilities.dp(12);
        cardShell.addView(cancelTv, clp);
      }

      // Fixed compact width, WRAP_CONTENT height, strictly CENTERED on screen!
      int cardW = Math.min(AndroidUtilities.dp(276), Math.max(AndroidUtilities.dp(220), AndroidUtilities.displaySize.x - AndroidUtilities.dp(48)));
      FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
          cardW,
          ViewGroup.LayoutParams.WRAP_CONTENT,
          Gravity.CENTER
      );
      addView(cardShell, clp);
    }

    void updateProgress(int pct, String subtitle) {
      pctTv.setText(pct + "%");
      barView.setProgress(pct / 100f);
      if (subtitle != null) subTv.setText(subtitle);
    }

    void releaseAndRemove(boolean animate) {
      if (removed) return;
      removed = true;
      cardShell.stopAnim();
      barView.stop();
      Runnable detach = () -> {
        try {
          if (getParent() instanceof ViewGroup) {
            ((ViewGroup) getParent()).removeView(this);
          }
        } catch (Throwable ignored) {}
      };
      if (animate) {
        animate().alpha(0f).setDuration(140L).withEndAction(detach).start();
      } else {
        detach.run();
      }
    }
  }

  // Draws the dark rounded card fill AND the shimmering neon SweepGradient border directly around itself!
  private static final class NeonCardShell extends LinearLayout {
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint baseRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix mat = new Matrix();
    private SweepGradient grad;
    private float lastCx = -1f, lastCy = -1f;
    private boolean running = true;

    private final Runnable tick = new Runnable() {
      @Override public void run() {
        if (!running || !isAttachedToWindow()) return;
        invalidate();
        postDelayed(this, 36L);
      }
    };

    NeonCardShell(Context ctx) {
      super(ctx);
      setWillNotDraw(false);
      fillPaint.setStyle(Paint.Style.FILL);
      fillPaint.setColor(0xF00B111E);
      baseRim.setStyle(Paint.Style.STROKE);
      baseRim.setStrokeWidth(AndroidUtilities.dpf2(0.9f));
      baseRim.setColor(0x553B82F6);
      glowRim.setStyle(Paint.Style.STROKE);
      glowRim.setStrokeWidth(AndroidUtilities.dpf2(2.4f));
    }

    void stopAnim() {
      running = false;
      removeCallbacks(tick);
    }

    @Override protected void onAttachedToWindow() {
      super.onAttachedToWindow();
      running = true;
      postDelayed(tick, 36L);
    }

    @Override protected void onDetachedFromWindow() {
      super.onDetachedFromWindow();
      stopAnim();
    }

    @Override protected void dispatchDraw(Canvas c) {
      float w = getWidth(), h = getHeight();
      if (w > 0 && h > 0) {
        float ins = AndroidUtilities.dpf2(1.4f);
        rf.set(ins, ins, w - ins, h - ins);
        float rad = AndroidUtilities.dpf2(CARD_RADIUS_DP);
        fillPaint.setColor(Theme.isCurrentThemeDark() ? 0xF20A101C : 0xF5111827);
        c.drawRoundRect(rf, rad, rad, fillPaint);
        super.dispatchDraw(c);
        c.drawRoundRect(rf, rad, rad, baseRim);
        float cx = rf.centerX(), cy = rf.centerY();
        if (grad == null || Math.abs(cx - lastCx) > 3f || Math.abs(cy - lastCy) > 3f) {
          lastCx = cx; lastCy = cy;
          grad = new SweepGradient(cx, cy, DrgEffects.DEEP_BLUE_COLORS, null);
        }
        float deg = ((SystemClock.uptimeMillis() % 4800L) / 4800f) * 360f;
        mat.setRotate(deg, cx, cy);
        grad.setLocalMatrix(mat);
        glowRim.setShader(grad);
        glowRim.setAlpha(245);
        c.drawRoundRect(rf, rad, rad, glowRim);
        return;
      }
      super.dispatchDraw(c);
    }
  }

  private static final class NeonBarView extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final RectF fillRf = new RectF();
    private LinearGradient grad;
    private float target = 0f;
    private float shown = 0f;
    private int lastW = -1;
    private boolean running = true;

    private final Runnable anim = new Runnable() {
      @Override public void run() {
        if (!running || !isAttachedToWindow()) return;
        float diff = target - shown;
        if (Math.abs(diff) > 0.002f) {
          shown += diff * 0.25f;
          invalidate();
        }
        postDelayed(this, 24L);
      }
    };

    NeonBarView(Context ctx) {
      super(ctx);
      track.setStyle(Paint.Style.FILL);
      track.setColor(0x3864748B);
      fill.setStyle(Paint.Style.FILL);
    }

    void setProgress(float p) {
      target = Math.max(0f, Math.min(1f, p));
      invalidate();
    }

    void stop() {
      running = false;
      removeCallbacks(anim);
    }

    @Override protected void onAttachedToWindow() {
      super.onAttachedToWindow();
      running = true;
      postDelayed(anim, 24L);
    }

    @Override protected void onDetachedFromWindow() {
      super.onDetachedFromWindow();
      stop();
    }

    @Override protected void onDraw(Canvas c) {
      float w = getWidth(), h = getHeight();
      if (w <= 0 || h <= 0) return;
      float r = h * 0.5f;
      rf.set(0f, 0f, w, h);
      c.drawRoundRect(rf, r, r, track);

      float fw = Math.max(shown > 0.005f ? h : 0f, w * shown);
      if (fw > 0f) {
        if (grad == null || lastW != (int) w) {
          lastW = (int) w;
          grad = new LinearGradient(0f, 0f, w, 0f,
              new int[]{0xFF2563EB, 0xFF00E5FF, 0xFF60A5FA},
              new float[]{0f, 0.55f, 1f},
              Shader.TileMode.CLAMP);
          fill.setShader(grad);
        }
        fillRf.set(0f, 0f, fw, h);
        c.drawRoundRect(fillRf, r, r, fill);
      }
    }
  }
}
