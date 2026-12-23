package org.telegram.messenger;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import org.telegram.ui.ActionBar.Theme;

public class DrgIcons {
  public static final int ADAPTIVE = 0x01000001;

  public static final int GHOST = 1;
  public static final int FORWARD_CHAT = 2;
  public static final int RADAR = 3;
  public static final int ANTI_DELETE = 4;
  public static final int UNLIM_SELECT = 5;
  public static final int VOICE_CHANGER = 6;
  public static final int VOICE_TIMING = 7;
  public static final int MUTE_PM = 8;
  public static final int DELETE_OWN = 9;
  public static final int LOG = 10;

  public static final int GHOST_MSG = 11;
  public static final int GHOST_STORIES = 12;
  public static final int GHOST_ONLINE = 13;
  public static final int GHOST_TYPING = 14;
  public static final int GHOST_AUTO_OFFLINE = 15;
  public static final int GHOST_INTERACT = 16;

  public static final int CHEVRON_RIGHT = 17;
  public static final int CHECK = 18;

  public static final int BYPASS_PROTECT = 19;
  public static final int FOLDER_PRIVATE = 20;
  public static final int FOLDER_GROUPS = 21;
  public static final int FOLDER_CHANNELS = 22;

  public static final int TDATA_IMPORT = 23;
  public static final int TDATA_EXPORT = 24;
  public static final int SHIELD = 25;
  public static final int AUTO_DELETE_OWN = 26;
  public static final int FACE_BLUR = 27;
  public static final int SELF_DESTRUCT = 28;
  public static final int CHAT_LOCK = 29;
  public static final int DEAD_MAN = 30;
  public static final int DISGUISE = 31;

  public static int adaptiveColor() {
    try {
      return Theme.isCurrentThemeDark() ? 0xFFFFFFFF : 0xFF1E232B;
    } catch (Throwable ignored) {
      return 0xFFFFFFFF;
    }
  }

  public static Drawable makeAdaptiveSvg(final int type) {
    return makeSvg(type, ADAPTIVE);
  }

  public static View makeSwitchView(Context ctx, boolean initialOn) {
    final View v = new View(ctx);
    v.setTag(Boolean.valueOf(initialOn));
    v.setBackground(new Drawable() {
      private final Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
      private final Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
      private final RectF rf = new RectF();

      @Override
      public void draw(Canvas c) {
        Rect b = getBounds();
        float w = b.width(), h = b.height();
        if (w <= 0 || h <= 0) return;
        boolean on = Boolean.TRUE.equals(v.getTag());
        float pad = AndroidUtilities.dp(1.5f);
        rf.set(pad, pad, w - pad, h - pad);
        float rad = rf.height() / 2f;

        fp.setStyle(Paint.Style.FILL);
        fp.setColor(on ? 0xFF2ECC71 : 0xFFE74C3C);
        c.drawRoundRect(rf, rad, rad, fp);

        sp.setStyle(Paint.Style.STROKE);
        sp.setStrokeWidth(Math.max(1f, AndroidUtilities.dp(1)));
        sp.setColor(on ? 0xFF58D68D : 0xFFFF7675);
        c.drawRoundRect(rf, rad, rad, sp);

        float kr = rad - AndroidUtilities.dp(2.2f);
        float kx = on ? (rf.right - rad) : (rf.left + rad);
        float ky = rf.centerY();
        fp.setColor(0xFFFFFFFF);
        c.drawCircle(kx, ky, kr, fp);
      }

      @Override public void setAlpha(int alpha) {}
      @Override public void setColorFilter(ColorFilter colorFilter) {}
      @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    });
    return v;
  }

  public static void setSwitchState(View switchView, boolean on) {
    if (switchView != null) {
      switchView.setTag(Boolean.valueOf(on));
      switchView.invalidate();
    }
  }

  public static Drawable makeTransparentIcon() {
    return new Drawable() {
      @Override public void draw(Canvas canvas) {}
      @Override public void setAlpha(int alpha) {}
      @Override public void setColorFilter(ColorFilter colorFilter) {}
      @Override public int getOpacity() { return PixelFormat.TRANSPARENT; }
      @Override public int getIntrinsicWidth() { return AndroidUtilities.dp(24); }
      @Override public int getIntrinsicHeight() { return AndroidUtilities.dp(24); }
    };
  }

  private static void drawRoundedFolder(Canvas c, Path path, Paint p, float cx, float cy, float r) {
    float x0 = cx - r * 0.86f;
    float x1 = cx + r * 0.86f;
    float yt = cy - r * 0.68f;
    float y0 = cy - r * 0.40f;
    float y1 = cy + r * 0.72f;
    float cr = r * 0.26f;

    path.reset();
    path.moveTo(x0, yt + cr);
    path.quadTo(x0, yt, x0 + cr, yt);
    path.lineTo(cx - r * 0.24f, yt);
    path.cubicTo(cx - r * 0.04f, yt, cx - r * 0.02f, y0, cx + r * 0.16f, y0);
    path.lineTo(x1 - cr, y0);
    path.quadTo(x1, y0, x1, y0 + cr);
    path.lineTo(x1, y1 - cr);
    path.quadTo(x1, y1, x1 - cr, y1);
    path.lineTo(x0 + cr, y1);
    path.quadTo(x0, y1, x0, y1 - cr);
    path.close();
    c.drawPath(path, p);
  }

  public static Drawable makeSvg(final int type, final int color) {
    final boolean isAdaptive = (color == ADAPTIVE);
    return new Drawable() {
      private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
      private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
      {
        int initCol = isAdaptive ? adaptiveColor() : color;
        p.setColor(initCol);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(AndroidUtilities.dpf2(1.8f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);

        fillP.setColor(initCol);
        fillP.setStyle(Paint.Style.FILL);
      }

      @Override
      public void draw(Canvas c) {
        if (isAdaptive) {
          int ac = adaptiveColor();
          p.setColor(ac);
          fillP.setColor(ac);
        }
        Rect b = getBounds();
        float cx = b.exactCenterX();
        float cy = b.exactCenterY();
        float r = Math.min(b.width(), b.height()) * 0.37f;
        Path path = new Path();

        switch (type) {
          case GHOST: {
            path.moveTo(cx - r * 0.68f, cy + r * 0.82f);
            path.lineTo(cx - r * 0.68f, cy - r * 0.14f);
            path.cubicTo(cx - r * 0.68f, cy - r * 0.96f, cx + r * 0.68f, cy - r * 0.96f, cx + r * 0.68f, cy - r * 0.14f);
            path.lineTo(cx + r * 0.68f, cy + r * 0.82f);
            path.lineTo(cx + r * 0.34f, cy + r * 0.56f);
            path.lineTo(cx, cy + r * 0.84f);
            path.lineTo(cx - r * 0.34f, cy + r * 0.56f);
            path.close();
            c.drawPath(path, p);
            c.drawCircle(cx - r * 0.24f, cy - r * 0.14f, r * 0.11f, fillP);
            c.drawCircle(cx + r * 0.24f, cy - r * 0.14f, r * 0.11f, fillP);
            break;
          }
          case FORWARD_CHAT: {
            path.moveTo(cx - r * 0.85f, cy + r * 0.55f);
            path.cubicTo(cx - r * 0.85f, cy - r * 0.05f, cx - r * 0.42f, cy - r * 0.28f, cx + r * 0.28f, cy - r * 0.28f);
            path.lineTo(cx + r * 0.02f, cy - r * 0.62f);
            path.moveTo(cx + r * 0.28f, cy - r * 0.28f);
            path.lineTo(cx + r * 0.02f, cy + r * 0.06f);
            path.moveTo(cx + r * 0.48f, cy - r * 0.62f);
            path.lineTo(cx + r * 0.84f, cy - r * 0.28f);
            path.lineTo(cx + r * 0.48f, cy + r * 0.06f);
            c.drawPath(path, p);
            break;
          }
          case RADAR: {
            c.drawCircle(cx, cy, r * 0.86f, p);
            c.drawCircle(cx, cy, r * 0.44f, p);
            c.drawCircle(cx, cy, r * 0.11f, fillP);
            c.drawLine(cx, cy, cx + r * 0.62f, cy - r * 0.62f, p);
            c.drawCircle(cx + r * 0.48f, cy + r * 0.26f, r * 0.12f, fillP);
            break;
          }
          case ANTI_DELETE: {
            path.moveTo(cx, cy - r * 0.9f);
            path.lineTo(cx + r * 0.74f, cy - r * 0.58f);
            path.lineTo(cx + r * 0.74f, cy + r * 0.02f);
            path.cubicTo(cx + r * 0.74f, cy + r * 0.52f, cx + r * 0.34f, cy + r * 0.8f, cx, cy + r * 0.94f);
            path.cubicTo(cx - r * 0.34f, cy + r * 0.8f, cx - r * 0.74f, cy + r * 0.52f, cx - r * 0.74f, cy + r * 0.02f);
            path.lineTo(cx - r * 0.74f, cy - r * 0.58f);
            path.close();
            c.drawPath(path, p);
            Path chk = new Path();
            chk.moveTo(cx - r * 0.32f, cy + r * 0.02f);
            chk.lineTo(cx - r * 0.06f, cy + r * 0.28f);
            chk.lineTo(cx + r * 0.36f, cy - r * 0.22f);
            c.drawPath(chk, p);
            break;
          }
          case UNLIM_SELECT: {
            c.drawRoundRect(new RectF(cx - r * 0.84f, cy - r * 0.68f, cx - r * 0.18f, cy - r * 0.02f), r * 0.14f, r * 0.14f, p);
            path.moveTo(cx - r * 0.68f, cy - r * 0.36f);
            path.lineTo(cx - r * 0.52f, cy - r * 0.2f);
            path.lineTo(cx - r * 0.3f, cy - r * 0.48f);
            c.drawRoundRect(new RectF(cx - r * 0.84f, cy + r * 0.14f, cx - r * 0.18f, cy + r * 0.8f), r * 0.14f, r * 0.14f, p);
            path.moveTo(cx - r * 0.68f, cy + r * 0.46f);
            path.lineTo(cx - r * 0.52f, cy + r * 0.62f);
            path.lineTo(cx - r * 0.3f, cy + r * 0.34f);
            path.moveTo(cx + r * 0.08f, cy - r * 0.35f);
            path.lineTo(cx + r * 0.86f, cy - r * 0.35f);
            path.moveTo(cx + r * 0.08f, cy + r * 0.47f);
            path.lineTo(cx + r * 0.86f, cy + r * 0.47f);
            c.drawPath(path, p);
            break;
          }
          case VOICE_CHANGER: {
            c.drawRoundRect(new RectF(cx - r * 0.46f, cy - r * 0.82f, cx + r * 0.02f, cy + r * 0.12f), r * 0.24f, r * 0.24f, p);
            c.drawArc(new RectF(cx - r * 0.7f, cy - r * 0.36f, cx + r * 0.26f, cy + r * 0.42f), 0, 180, false, p);
            c.drawLine(cx - r * 0.22f, cy + r * 0.42f, cx - r * 0.22f, cy + r * 0.84f, p);
            c.drawLine(cx - r * 0.5f, cy + r * 0.84f, cx + r * 0.06f, cy + r * 0.84f, p);
            c.drawArc(new RectF(cx + r * 0.12f, cy - r * 0.48f, cx + r * 0.56f, cy + r * 0.18f), -55, 110, false, p);
            c.drawArc(new RectF(cx + r * 0.24f, cy - r * 0.72f, cx + r * 0.88f, cy + r * 0.42f), -55, 110, false, p);
            break;
          }
          case VOICE_TIMING: {
            c.drawCircle(cx, cy + r * 0.12f, r * 0.74f, p);
            c.drawLine(cx - r * 0.26f, cy - r * 0.86f, cx + r * 0.26f, cy - r * 0.86f, p);
            c.drawLine(cx, cy - r * 0.86f, cx, cy - r * 0.62f, p);
            c.drawLine(cx + r * 0.54f, cy - r * 0.52f, cx + r * 0.72f, cy - r * 0.7f, p);
            c.drawLine(cx, cy + r * 0.12f, cx, cy - r * 0.28f, p);
            c.drawLine(cx, cy + r * 0.12f, cx + r * 0.34f, cy + r * 0.28f, p);
            break;
          }
          case MUTE_PM: {
            path.moveTo(cx - r * 0.78f, cy - r * 0.24f);
            path.lineTo(cx - r * 0.36f, cy - r * 0.24f);
            path.lineTo(cx + r * 0.12f, cy - r * 0.68f);
            path.lineTo(cx + r * 0.12f, cy + r * 0.68f);
            path.lineTo(cx - r * 0.36f, cy + r * 0.24f);
            path.lineTo(cx - r * 0.78f, cy + r * 0.24f);
            path.close();
            c.drawPath(path, p);
            c.drawLine(cx + r * 0.42f, cy - r * 0.28f, cx + r * 0.88f, cy + r * 0.28f, p);
            c.drawLine(cx + r * 0.88f, cy - r * 0.28f, cx + r * 0.42f, cy + r * 0.28f, p);
            break;
          }
          case DELETE_OWN: {
            c.drawLine(cx - r * 0.76f, cy - r * 0.48f, cx + r * 0.76f, cy - r * 0.48f, p);
            path.moveTo(cx - r * 0.3f, cy - r * 0.48f);
            path.lineTo(cx - r * 0.22f, cy - r * 0.82f);
            path.lineTo(cx + r * 0.22f, cy - r * 0.82f);
            path.lineTo(cx + r * 0.3f, cy - r * 0.48f);
            path.moveTo(cx - r * 0.56f, cy - r * 0.48f);
            path.lineTo(cx - r * 0.46f, cy + r * 0.78f);
            path.lineTo(cx + r * 0.46f, cy + r * 0.78f);
            path.lineTo(cx + r * 0.56f, cy - r * 0.48f);
            c.drawPath(path, p);
            c.drawLine(cx - r * 0.18f, cy - r * 0.14f, cx - r * 0.14f, cy + r * 0.46f, p);
            c.drawLine(cx + r * 0.18f, cy - r * 0.14f, cx + r * 0.14f, cy + r * 0.46f, p);
            break;
          }
          case LOG: {
            c.drawRoundRect(new RectF(cx - r * 0.66f, cy - r * 0.84f, cx + r * 0.66f, cy + r * 0.84f), r * 0.18f, r * 0.18f, p);
            c.drawLine(cx - r * 0.36f, cy - r * 0.36f, cx + r * 0.36f, cy - r * 0.36f, p);
            c.drawLine(cx - r * 0.36f, cy, cx + r * 0.36f, cy, p);
            c.drawLine(cx - r * 0.36f, cy + r * 0.36f, cx + r * 0.16f, cy + r * 0.36f, p);
            break;
          }
          case GHOST_MSG: {
            path.moveTo(cx - r * 0.86f, cy + r * 0.08f);
            path.lineTo(cx - r * 0.52f, cy + r * 0.42f);
            path.lineTo(cx + r * 0.12f, cy - r * 0.34f);
            path.moveTo(cx - r * 0.24f, cy + r * 0.42f);
            path.lineTo(cx + r * 0.46f, cy - r * 0.34f);
            c.drawPath(path, p);
            c.drawLine(cx - r * 0.78f, cy - r * 0.72f, cx + r * 0.78f, cy + r * 0.72f, p);
            break;
          }
          case GHOST_STORIES: {
            c.drawArc(new RectF(cx - r * 0.78f, cy - r * 0.78f, cx + r * 0.78f, cy + r * 0.78f), -65, 220, false, p);
            c.drawArc(new RectF(cx - r * 0.78f, cy - r * 0.78f, cx + r * 0.78f, cy + r * 0.78f), 175, 100, false, p);
            c.drawCircle(cx, cy, r * 0.36f, p);
            c.drawLine(cx - r * 0.78f, cy - r * 0.72f, cx + r * 0.78f, cy + r * 0.72f, p);
            break;
          }
          case GHOST_ONLINE: {
            c.drawCircle(cx, cy + r * 0.46f, r * 0.13f, fillP);
            c.drawArc(new RectF(cx - r * 0.46f, cy, cx + r * 0.46f, cy + r * 0.92f), -135, 90, false, p);
            c.drawArc(new RectF(cx - r * 0.84f, cy - r * 0.38f, cx + r * 0.84f, cy + r * 1.3f), -135, 90, false, p);
            c.drawLine(cx - r * 0.78f, cy - r * 0.72f, cx + r * 0.78f, cy + r * 0.72f, p);
            break;
          }
          case GHOST_TYPING: {
            c.drawRoundRect(new RectF(cx - r * 0.8f, cy - r * 0.56f, cx + r * 0.8f, cy + r * 0.44f), r * 0.32f, r * 0.32f, p);
            c.drawCircle(cx - r * 0.36f, cy - r * 0.06f, r * 0.09f, fillP);
            c.drawCircle(cx, cy - r * 0.06f, r * 0.09f, fillP);
            c.drawCircle(cx + r * 0.36f, cy - r * 0.06f, r * 0.09f, fillP);
            c.drawLine(cx - r * 0.78f, cy - r * 0.74f, cx + r * 0.78f, cy + r * 0.74f, p);
            break;
          }
          case GHOST_AUTO_OFFLINE: {
            path.moveTo(cx + r * 0.22f, cy - r * 0.8f);
            path.cubicTo(cx - r * 0.54f, cy - r * 0.78f, cx - r * 0.88f, cy + r * 0.18f, cx - r * 0.22f, cy + r * 0.68f);
            path.cubicTo(cx + r * 0.18f, cy + r * 0.96f, cx + r * 0.72f, cy + r * 0.76f, cx + r * 0.84f, cy + r * 0.34f);
            path.cubicTo(cx + r * 0.26f, cy + r * 0.48f, cx - r * 0.18f, cy - r * 0.12f, cx + r * 0.22f, cy - r * 0.8f);
            c.drawPath(path, p);
            break;
          }
          case GHOST_INTERACT: {
            path.moveTo(cx - r * 0.9f, cy);
            path.quadTo(cx, cy - r * 0.74f, cx + r * 0.9f, cy);
            path.quadTo(cx, cy + r * 0.74f, cx - r * 0.9f, cy);
            c.drawPath(path, p);
            c.drawCircle(cx, cy, r * 0.26f, p);
            c.drawCircle(cx, cy, r * 0.09f, fillP);
            break;
          }
          case CHEVRON_RIGHT: {
            path.moveTo(cx - r * 0.24f, cy - r * 0.52f);
            path.lineTo(cx + r * 0.28f, cy);
            path.lineTo(cx - r * 0.24f, cy + r * 0.52f);
            c.drawPath(path, p);
            break;
          }
          case BYPASS_PROTECT: {
            c.drawRoundRect(new RectF(cx - r * 0.68f, cy - r * 0.14f, cx + r * 0.68f, cy + r * 0.84f), r * 0.2f, r * 0.2f, p);
            path.moveTo(cx - r * 0.42f, cy - r * 0.14f);
            path.lineTo(cx - r * 0.42f, cy - r * 0.44f);
            path.cubicTo(cx - r * 0.42f, cy - r * 0.94f, cx + r * 0.46f, cy - r * 0.94f, cx + r * 0.46f, cy - r * 0.44f);
            c.drawPath(path, p);
            c.drawCircle(cx, cy + r * 0.34f, r * 0.12f, fillP);
            break;
          }
          case FOLDER_PRIVATE: {
            c.drawCircle(cx, cy - r * 0.34f, r * 0.34f, p);
            path.moveTo(cx - r * 0.72f, cy + r * 0.78f);
            path.cubicTo(cx - r * 0.72f, cy + r * 0.22f, cx + r * 0.72f, cy + r * 0.22f, cx + r * 0.72f, cy + r * 0.78f);
            c.drawPath(path, p);
            break;
          }
          case FOLDER_GROUPS: {
            c.drawCircle(cx - r * 0.26f, cy - r * 0.3f, r * 0.28f, p);
            path.moveTo(cx - r * 0.82f, cy + r * 0.72f);
            path.cubicTo(cx - r * 0.82f, cy + r * 0.24f, cx + r * 0.3f, cy + r * 0.24f, cx + r * 0.3f, cy + r * 0.72f);
            c.drawCircle(cx + r * 0.38f, cy - r * 0.24f, r * 0.22f, p);
            path.moveTo(cx + r * 0.26f, cy + r * 0.22f);
            path.cubicTo(cx + r * 0.62f, cy + r * 0.24f, cx + r * 0.86f, cy + r * 0.44f, cx + r * 0.86f, cy + r * 0.72f);
            c.drawPath(path, p);
            break;
          }
          case FOLDER_CHANNELS: {
            path.moveTo(cx - r * 0.78f, cy - r * 0.16f);
            path.lineTo(cx - r * 0.3f, cy - r * 0.16f);
            path.lineTo(cx + r * 0.56f, cy - r * 0.68f);
            path.lineTo(cx + r * 0.56f, cy + r * 0.52f);
            path.lineTo(cx - r * 0.3f, cy + r * 0.16f);
            path.lineTo(cx - r * 0.78f, cy + r * 0.16f);
            path.close();
            path.moveTo(cx - r * 0.44f, cy + r * 0.16f);
            path.lineTo(cx - r * 0.28f, cy + r * 0.78f);
            c.drawPath(path, p);
            c.drawArc(new RectF(cx + r * 0.48f, cy - r * 0.4f, cx + r * 0.92f, cy + r * 0.24f), -55, 110, false, p);
            break;
          }
          case TDATA_IMPORT: {
            drawRoundedFolder(c, path, p, cx, cy, r);
            c.drawLine(cx, cy - r * 0.08f, cx, cy + r * 0.44f, p);
            Path ar = new Path();
            ar.moveTo(cx - r * 0.24f, cy + r * 0.20f);
            ar.lineTo(cx, cy + r * 0.44f);
            ar.lineTo(cx + r * 0.24f, cy + r * 0.20f);
            c.drawPath(ar, p);
            break;
          }
          case TDATA_EXPORT: {
            drawRoundedFolder(c, path, p, cx, cy, r);
            c.drawLine(cx, cy + r * 0.44f, cx, cy - r * 0.08f, p);
            Path ar = new Path();
            ar.moveTo(cx - r * 0.24f, cy + r * 0.16f);
            ar.lineTo(cx, cy - r * 0.08f);
            ar.lineTo(cx + r * 0.24f, cy + r * 0.16f);
            c.drawPath(ar, p);
            break;
          }
          case SHIELD: {
            path.moveTo(cx, cy - r * 0.92f);
            path.lineTo(cx + r * 0.78f, cy - r * 0.56f);
            path.lineTo(cx + r * 0.78f, cy + r * 0.06f);
            path.cubicTo(cx + r * 0.78f, cy + r * 0.56f, cx + r * 0.36f, cy + r * 0.82f, cx, cy + r * 0.94f);
            path.cubicTo(cx - r * 0.36f, cy + r * 0.82f, cx - r * 0.78f, cy + r * 0.56f, cx - r * 0.78f, cy + r * 0.06f);
            path.lineTo(cx - r * 0.78f, cy - r * 0.56f);
            path.close();
            c.drawPath(path, p);
            break;
          }
          case AUTO_DELETE_OWN: {
            c.drawArc(new RectF(cx - r * 0.76f, cy - r * 0.66f, cx + r * 0.76f, cy + r * 0.86f), -60, 290, false, p);
            c.drawLine(cx - r * 0.24f, cy - r * 0.92f, cx + r * 0.24f, cy - r * 0.92f, p);
            c.drawLine(cx, cy - r * 0.92f, cx, cy - r * 0.68f, p);
            c.drawLine(cx, cy + r * 0.1f, cx, cy - r * 0.32f, p);
            c.drawLine(cx, cy + r * 0.1f, cx + r * 0.34f, cy + r * 0.24f, p);
            c.drawCircle(cx + r * 0.52f, cy - r * 0.56f, r * 0.12f, fillP);
            break;
          }
          case FACE_BLUR: {
            c.drawRoundRect(new RectF(cx - r * 0.84f, cy - r * 0.84f, cx + r * 0.84f, cy + r * 0.84f), r * 0.34f, r * 0.34f, p);
            c.drawCircle(cx, cy - r * 0.16f, r * 0.30f, p);
            path.moveTo(cx - r * 0.50f, cy + r * 0.58f);
            path.cubicTo(cx - r * 0.50f, cy + r * 0.20f, cx + r * 0.50f, cy + r * 0.20f, cx + r * 0.50f, cy + r * 0.58f);
            c.drawPath(path, p);
            c.drawCircle(cx - r * 0.52f, cy - r * 0.48f, r * 0.08f, fillP);
            c.drawCircle(cx + r * 0.52f, cy - r * 0.48f, r * 0.08f, fillP);
            break;
          }
          case SELF_DESTRUCT: {
            // Smooth, rounded skull silhouette
            path.moveTo(cx - r * 0.44f, cy + r * 0.36f);
            path.cubicTo(cx - r * 0.86f, cy + r * 0.22f, cx - r * 0.86f, cy - r * 0.82f, cx, cy - r * 0.82f);
            path.cubicTo(cx + r * 0.86f, cy - r * 0.82f, cx + r * 0.86f, cy + r * 0.22f, cx + r * 0.44f, cy + r * 0.36f);
            path.cubicTo(cx + r * 0.44f, cy + r * 0.72f, cx + r * 0.36f, cy + r * 0.80f, cx + r * 0.20f, cy + r * 0.80f);
            path.lineTo(cx - r * 0.20f, cy + r * 0.80f);
            path.cubicTo(cx - r * 0.36f, cy + r * 0.80f, cx - r * 0.44f, cy + r * 0.72f, cx - r * 0.44f, cy + r * 0.36f);
            path.close();
            c.drawPath(path, p);
            c.drawCircle(cx - r * 0.30f, cy - r * 0.04f, r * 0.17f, fillP);
            c.drawCircle(cx + r * 0.30f, cy - r * 0.04f, r * 0.17f, fillP);
            c.drawCircle(cx, cy + r * 0.22f, r * 0.08f, fillP);
            c.drawLine(cx - r * 0.16f, cy + r * 0.56f, cx - r * 0.16f, cy + r * 0.76f, p);
            c.drawLine(cx + r * 0.16f, cy + r * 0.56f, cx + r * 0.16f, cy + r * 0.76f, p);
            break;
          }
          case CHAT_LOCK: {
            c.drawRoundRect(new RectF(cx - r * 0.66f, cy - r * 0.10f, cx + r * 0.66f, cy + r * 0.82f), r * 0.22f, r * 0.22f, p);
            c.drawArc(new RectF(cx - r * 0.42f, cy - r * 0.76f, cx + r * 0.42f, cy + r * 0.08f), 180f, 180f, false, p);
            c.drawCircle(cx, cy + r * 0.36f, r * 0.11f, fillP);
            break;
          }
          case DEAD_MAN: {
            // Nuclear / radiation trefoil symbol
            c.drawCircle(cx, cy, r * 0.86f, p);
            float innerR = r * 0.25f;
            float outerR = r * 0.66f;
            RectF outerOval = new RectF(cx - outerR, cy - outerR, cx + outerR, cy + outerR);
            RectF innerOval = new RectF(cx - innerR, cy - innerR, cx + innerR, cy + innerR);
            float[] startAngles = {-120f, 0f, 120f};
            for (float sa : startAngles) {
              path.reset();
              path.arcTo(outerOval, sa, 60f, true);
              path.arcTo(innerOval, sa + 60f, -60f, false);
              path.close();
              c.drawPath(path, fillP);
            }
            c.drawCircle(cx, cy, r * 0.14f, fillP);
            break;
          }
          case DISGUISE: {
            // Clean calculator body icon
            c.drawRoundRect(new RectF(cx - r * 0.68f, cy - r * 0.82f, cx + r * 0.68f, cy + r * 0.82f), r * 0.22f, r * 0.22f, p);
            c.drawRoundRect(new RectF(cx - r * 0.44f, cy - r * 0.56f, cx + r * 0.44f, cy - r * 0.22f), r * 0.08f, r * 0.08f, p);
            c.drawCircle(cx - r * 0.30f, cy + r * 0.10f, r * 0.09f, fillP);
            c.drawCircle(cx, cy + r * 0.10f, r * 0.09f, fillP);
            c.drawCircle(cx + r * 0.30f, cy + r * 0.10f, r * 0.09f, fillP);
            c.drawCircle(cx - r * 0.30f, cy + r * 0.46f, r * 0.09f, fillP);
            c.drawCircle(cx, cy + r * 0.46f, r * 0.09f, fillP);
            c.drawCircle(cx + r * 0.30f, cy + r * 0.46f, r * 0.09f, fillP);
            break;
          }
          case CHECK:
          default: {
            path.moveTo(cx - r * 0.6f, cy);
            path.lineTo(cx - r * 0.15f, cy + r * 0.48f);
            path.lineTo(cx + r * 0.65f, cy - r * 0.45f);
            c.drawPath(path, p);
            break;
          }
        }
      }

      @Override public void setAlpha(int a) { p.setAlpha(a); fillP.setAlpha(a); }
      @Override public void setColorFilter(ColorFilter cf) {
        if (!isAdaptive) { p.setColorFilter(cf); fillP.setColorFilter(cf); }
      }
      @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
      @Override public int getIntrinsicWidth() { return AndroidUtilities.dp(24); }
      @Override public int getIntrinsicHeight() { return AndroidUtilities.dp(24); }
    };
  }
}
