package org.telegram.messenger;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.telegram.ui.LaunchActivity;
import java.lang.ref.WeakReference;

/**
 * Compact, NON-BLOCKING top floating progress pill matching DrgPluginManager's
 * Gemini Expressive Progress Capsule (used by "Forward to all chats").
 * Supports silky-smooth 60fps continuous glide between milestones (0% -> 100%)
 * so audio conversion never appears stuck at 5% or 10%, while keeping chat usable.
 */
public class DrgVoiceProgress {
  private static volatile WeakReference<ProgressCapsuleView> activeRef = new WeakReference<>(null);
  private static volatile String curTitle = "";

  public static void show(final Context ctx, final String title, final String subtitle, final Runnable onCancel) {
    curTitle = (title != null && !title.isEmpty()) ? title : DrgLang.get("vai_processing");
    DrgPluginManager.H.post(() -> {
      try {
        Activity act = resolveActivity(ctx);
        if (act == null || act.isFinishing()) return;
        ViewGroup decor = (ViewGroup) act.getWindow().getDecorView();
        if (decor == null) return;

        dismissImmediate();

        ProgressCapsuleView pill = new ProgressCapsuleView(act, onCancel);
        pill.setStatus(curTitle, 0, 0, subtitle);

        int topM = AndroidUtilities.statusBarHeight + AndroidUtilities.dp(10);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP | Gravity.CENTER_HORIZONTAL
        );
        lp.topMargin = topM;
        lp.leftMargin = AndroidUtilities.dp(14);
        lp.rightMargin = AndroidUtilities.dp(14);
        decor.addView(pill, lp);

        pill.setAlpha(0f);
        pill.setTranslationY(-AndroidUtilities.dp(18));
        pill.animate().alpha(1f).translationY(0f).setDuration(200L).start();
        activeRef = new WeakReference<>(pill);
      } catch (Throwable ignored) {}
    });
  }

  public static void update(final int percent, final String subtitle) {
    update(percent, percent, subtitle);
  }

  public static void update(final int percent, final int softCeiling, final String subtitle) {
    final int clamped = Math.max(0, Math.min(100, percent));
    final int ceil = Math.max(clamped, Math.min(99, softCeiling));
    final String titleSnap = curTitle;
    DrgPluginManager.H.post(() -> {
      ProgressCapsuleView pill = activeRef.get();
      if (pill != null) {
        pill.setStatus(titleSnap, clamped, ceil, subtitle);
      }
    });
  }

  public static void completeAndDismiss() {
    final String titleSnap = curTitle;
    DrgPluginManager.H.post(() -> {
      ProgressCapsuleView pill = activeRef.get();
      if (pill != null) {
        activeRef = new WeakReference<>(null);
        pill.finishToHundredAndRemove(titleSnap);
      }
    });
  }

  public static void dismiss() {
    DrgPluginManager.H.post(() -> {
      ProgressCapsuleView pill = activeRef.get();
      if (pill != null) {
        activeRef = new WeakReference<>(null);
        pill.removeSelf(true);
      }
    });
  }

  private static void dismissImmediate() {
    ProgressCapsuleView pill = activeRef.get();
    if (pill != null) {
      activeRef = new WeakReference<>(null);
      pill.removeSelf(false);
    }
  }

  private static String formatLabel(String title, int pct, String sub) {
    String base = (title != null ? title.replace("...", "").trim() : "AI");
    if (sub != null && !sub.isEmpty()) {
      return base + "  " + pct + "%  •  " + sub;
    }
    return base + "  " + pct + "%";
  }

  private static Activity resolveActivity(Context ctx) {
    if (ctx instanceof Activity && !((Activity) ctx).isFinishing()) return (Activity) ctx;
    if (LaunchActivity.instance != null && !LaunchActivity.instance.isFinishing()) {
      return LaunchActivity.instance;
    }
    return null;
  }

  private static final class ProgressCapsuleView extends LinearLayout {
    private final TextView labelTv;
    private String baseTitle = "AI";
    private String curSub = "";
    private float targetPct = 0f;
    private float softCeiling = 0f;
    private float displayPct = 0f;
    private int lastShownInt = -1;
    private boolean finishing = false;
    private boolean tickScheduled = false;
    private boolean removed = false;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path clipPath = new Path();

    private final Runnable animTick = new Runnable() {
      @Override public void run() {
        tickScheduled = false;
        if (removed || !isAttachedToWindow()) return;

        if (finishing) {
          displayPct += (100f - displayPct) * 0.34f + 1.4f;
          if (displayPct >= 99.6f) {
            displayPct = 100f;
            syncTextIfNeeded();
            invalidate();
            postDelayed(() -> removeSelf(true), 120L);
            return;
          }
        } else {
          if (displayPct < targetPct) {
            float step = Math.max(0.35f, (targetPct - displayPct) * 0.18f);
            displayPct = Math.min(targetPct, displayPct + step);
          } else if (displayPct < softCeiling) {
            float rem = softCeiling - displayPct;
            float creep = Math.max(0.03f, Math.min(0.14f, rem * 0.0055f));
            displayPct = Math.min(softCeiling, displayPct + creep);
          }
        }

        syncTextIfNeeded();
        invalidate();
        tickScheduled = true;
        postDelayed(this, 16L);
      }
    };

    ProgressCapsuleView(Context ctx, final Runnable onCancel) {
      super(ctx);
      setOrientation(HORIZONTAL);
      setGravity(Gravity.CENTER_VERTICAL);
      setClickable(false);
      setFocusable(false);

      bgPaint.setStyle(Paint.Style.FILL);
      bgPaint.setColor(0xEB071124);
      fillPaint.setStyle(Paint.Style.FILL);
      sheenPaint.setStyle(Paint.Style.FILL);
      rimPaint.setStyle(Paint.Style.STROKE);
      rimPaint.setStrokeWidth(AndroidUtilities.dpf2(1.25f));

      labelTv = new TextView(ctx);
      labelTv.setTextColor(0xFFFFFFFF);
      labelTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
      labelTv.setTypeface(DrgStyle.fontMedium());
      labelTv.setSingleLine(true);
      labelTv.setMaxLines(1);
      labelTv.setEllipsize(TextUtils.TruncateAt.END);
      labelTv.setMaxWidth(AndroidUtilities.dp(290));
      labelTv.setGravity(Gravity.CENTER_VERTICAL);
      labelTv.setPadding(
          AndroidUtilities.dp(16),
          AndroidUtilities.dp(8),
          onCancel != null ? AndroidUtilities.dp(8) : AndroidUtilities.dp(16),
          AndroidUtilities.dp(8)
      );
      labelTv.setShadowLayer(AndroidUtilities.dpf2(2f), 0f, AndroidUtilities.dpf2(0.8f), 0x80000000);
      addView(labelTv, new LinearLayout.LayoutParams(-2, -2));

      if (onCancel != null) {
        TextView closeBtn = new TextView(ctx);
        closeBtn.setText("✕");
        closeBtn.setTextColor(0xCCFFFFFF);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setClickable(true);
        closeBtn.setPadding(
            AndroidUtilities.dp(8),
            AndroidUtilities.dp(6),
            AndroidUtilities.dp(14),
            AndroidUtilities.dp(6)
        );
        closeBtn.setOnClickListener(v -> {
          try { onCancel.run(); } catch (Throwable ignored) {}
          dismiss();
        });
        addView(closeBtn, new LinearLayout.LayoutParams(-2, -2));
      }

      setBackground(new Drawable() {
        @Override public void draw(Canvas c) {
          Rect b = getBounds();
          int w = b.width(), h = b.height();
          if (w <= 0 || h <= 0) return;
          float ins = AndroidUtilities.dpf2(0.8f);
          rf.set(b.left + ins, b.top + ins, b.right - ins, b.bottom - ins);
          float rad = rf.height() * 0.5f;

          c.drawRoundRect(rf, rad, rad, bgPaint);

          clipPath.reset();
          clipPath.addRoundRect(rf, rad, rad, Path.Direction.CW);
          c.save();
          c.clipPath(clipPath);

          long now = SystemClock.uptimeMillis();
          float fillRight = rf.left + rf.width() * (Math.max(0f, Math.min(100f, displayPct)) / 100f);
          if (fillRight > rf.left + 1f) {
            fillPaint.setShader(new LinearGradient(
                rf.left, rf.top, Math.max(rf.left + 2f, fillRight), rf.bottom,
                new int[]{0xEB0E2A6F, 0xF21D4ED8, 0xF538BDF8},
                null, Shader.TileMode.CLAMP));
            c.drawRect(rf.left, rf.top, fillRight, rf.bottom, fillPaint);

            float sw = rf.width() * 0.32f;
            float sp = ((now % 1400L) / 1400f);
            float sx = rf.left - sw + (fillRight - rf.left + sw * 2f) * sp;
            sheenPaint.setShader(new LinearGradient(
                sx, 0f, sx + sw, 0f,
                new int[]{0x00FFFFFF, 0x4893C5FD, 0x00FFFFFF},
                null, Shader.TileMode.CLAMP));
            c.drawRect(rf.left, rf.top, fillRight, rf.bottom, sheenPaint);
          }
          c.restore();

          rimPaint.setShader(new LinearGradient(
              rf.left, rf.top, rf.right, rf.bottom,
              new int[]{0xAA60A5FA, 0x662563EB, 0x9938BDF8},
              null, Shader.TileMode.CLAMP));
          c.drawRoundRect(rf, rad, rad, rimPaint);

          ensureTick();
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
      });

      if (Build.VERSION.SDK_INT >= 21) {
        setElevation(AndroidUtilities.dp(12));
      }
    }

    private void ensureTick() {
      if (!tickScheduled && !removed && isAttachedToWindow()) {
        tickScheduled = true;
        postDelayed(animTick, 16L);
      }
    }

    private void syncTextIfNeeded() {
      int shown = Math.max(0, Math.min(100, Math.round(displayPct)));
      if (shown != lastShownInt) {
        lastShownInt = shown;
        labelTv.setText(formatLabel(baseTitle, shown, curSub));
      }
    }

    void setStatus(String title, int pct, int ceil, String sub) {
      if (finishing || removed) return;
      baseTitle = (title != null && !title.isEmpty()) ? title : "AI";
      curSub = (sub != null) ? sub : "";
      // Never jump backwards visually during smooth progression
      if (pct > targetPct) targetPct = pct;
      if (ceil > softCeiling) softCeiling = ceil;
      if (targetPct > softCeiling) softCeiling = targetPct;
      lastShownInt = -1;
      syncTextIfNeeded();
      invalidate();
      ensureTick();
    }

    void finishToHundredAndRemove(String title) {
      if (removed) return;
      if (title != null && !title.isEmpty()) baseTitle = title;
      curSub = "";
      finishing = true;
      targetPct = 100f;
      softCeiling = 100f;
      lastShownInt = -1;
      syncTextIfNeeded();
      invalidate();
      ensureTick();
    }

    void removeSelf(boolean animate) {
      if (removed) return;
      removed = true;
      removeCallbacks(animTick);
      Runnable detach = () -> {
        try {
          if (getParent() instanceof ViewGroup) {
            ((ViewGroup) getParent()).removeView(this);
          }
        } catch (Throwable ignored) {}
      };
      if (animate) {
        animate().alpha(0f).translationY(-AndroidUtilities.dp(14)).setDuration(160L).withEndAction(detach).start();
      } else {
        detach.run();
      }
    }

    @Override protected void onDetachedFromWindow() {
      super.onDetachedFromWindow();
      removeCallbacks(animTick);
      tickScheduled = false;
    }
  }
}
