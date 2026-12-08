package org.telegram.messenger;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.ui.LaunchActivity;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Remote access control guard synced from the DrgGram Google Doc.
 * Developer lists banned Telegram user IDs (one per line beneath the channel link).
 * Ban status is cached persistently so it remains enforced even offline, and clears
 * automatically on the next online check once the user ID is removed from the document.
 */
public class DrgAccessGuard {
  private static final String PREF_NAME = "drg_global";
  private static final String KEY_BAN_LOCKED = "drg_ban_locked_v1";
  private static final String KEY_BANNED_IDS = "drg_banned_uids_v1";
  private static final Pattern LINE_UID_PAT = Pattern.compile("^\\s*(?:id\\s*[:=]?\\s*)?(\\d{5,15})(?:\\s.*|$)", Pattern.CASE_INSENSITIVE);

  private static volatile boolean bannedState = false;
  private static volatile boolean initialized = false;
  private static volatile WeakReference<Activity> lastActivityRef = new WeakReference<>(null);
  private static Dialog activeBanDialog = null;

  private static final Runnable retrySyncRunner = new Runnable() {
    @Override
    public void run() {
      if (!bannedState) return;
      try {
        DrgPluginManager.syncDocChannelAndJoinAll(true);
      } catch (Throwable ignored) {}
      if (bannedState) {
        DrgPluginManager.H.postDelayed(this, 12000L);
      }
    }
  };

  private static final Map<String, String> BANNED_TITLES = new HashMap<>();
  static {
    BANNED_TITLES.put("uk", "Вас заблоковано");
    BANNED_TITLES.put("ru", "Вы заблокированы");
    BANNED_TITLES.put("be", "Вы заблакіраваны");
    BANNED_TITLES.put("en", "You are banned");
    BANNED_TITLES.put("pl", "Zostałeś zablokowany");
    BANNED_TITLES.put("de", "Sie wurden gesperrt");
    BANNED_TITLES.put("fr", "Vous êtes bloqué");
    BANNED_TITLES.put("es", "Has sido bloqueado");
    BANNED_TITLES.put("it", "Sei stato bloccato");
    BANNED_TITLES.put("pt", "Você foi bloqueado");
    BANNED_TITLES.put("tr", "Engellendiniz");
    BANNED_TITLES.put("ar", "تم حظرك");
    BANNED_TITLES.put("fa", "شما مسدود شده‌اید");
    BANNED_TITLES.put("he", "נחסמת");
    BANNED_TITLES.put("iw", "נחסמת");
    BANNED_TITLES.put("hi", "आपको प्रतिबंधित कर दिया गया है");
    BANNED_TITLES.put("bn", "আপনাকে ব্লক করা হয়েছে");
    BANNED_TITLES.put("ur", "آپ کو بلاک کر دیا گیا ہے");
    BANNED_TITLES.put("zh", "您已被封禁");
    BANNED_TITLES.put("ja", "ブロックされています");
    BANNED_TITLES.put("ko", "차단되었습니다");
    BANNED_TITLES.put("nl", "Je bent geblokkeerd");
    BANNED_TITLES.put("cs", "Byli jste zablokováni");
    BANNED_TITLES.put("sk", "Boli ste zablokovaní");
    BANNED_TITLES.put("ro", "Ai fost blocat");
    BANNED_TITLES.put("hu", "Le lettél tiltva");
    BANNED_TITLES.put("bg", "Блокирани сте");
    BANNED_TITLES.put("sr", "Блокирани сте");
    BANNED_TITLES.put("hr", "Blokirani ste");
    BANNED_TITLES.put("sl", "Blokirani ste");
    BANNED_TITLES.put("el", "Έχετε αποκλειστεί");
    BANNED_TITLES.put("sv", "Du är blockerad");
    BANNED_TITLES.put("no", "Du er blokkert");
    BANNED_TITLES.put("nb", "Du er blokkert");
    BANNED_TITLES.put("da", "Du er blokeret");
    BANNED_TITLES.put("fi", "Sinut on estetty");
    BANNED_TITLES.put("lt", "Jūs esate užblokuotas");
    BANNED_TITLES.put("lv", "Jūs esat bloķēts");
    BANNED_TITLES.put("et", "Olete blokeeritud");
    BANNED_TITLES.put("kk", "Сіз бұғатталдыңыз");
    BANNED_TITLES.put("uz", "Siz bloklangansiz");
    BANNED_TITLES.put("az", "Siz bloklanmısınız");
    BANNED_TITLES.put("ka", "თქვენ დაბლოკილი ხართ");
    BANNED_TITLES.put("hy", "Դուք արգելափակված եք");
    BANNED_TITLES.put("id", "Anda telah diblokir");
    BANNED_TITLES.put("in", "Anda telah diblokir");
    BANNED_TITLES.put("ms", "Anda telah disekat");
    BANNED_TITLES.put("vi", "Bạn đã bị chặn");
    BANNED_TITLES.put("th", "คุณถูกบล็อก");
    BANNED_TITLES.put("tl", "Na-block ka");
    BANNED_TITLES.put("fil", "Na-block ka");
  }

  private static String getLocalizedBannedTitle() {
    try {
      String lang = Locale.getDefault().getLanguage();
      if (lang != null) {
        lang = lang.toLowerCase(Locale.US);
        String title = BANNED_TITLES.get(lang);
        if (title != null) return title;
      }
    } catch (Throwable ignored) {}
    return "You are banned";
  }

  private static SharedPreferences prefs() {
    Context ctx = ApplicationLoader.applicationContext;
    return (ctx != null) ? ctx.getSharedPreferences(PREF_NAME, 0) : null;
  }

  private static Set<Long> getActiveUserIds() {
    Set<Long> ids = new HashSet<>();
    for (int i = 0; i < 100; i++) {
      try {
        UserConfig uc = UserConfig.getInstance(i);
        if (uc != null && uc.isClientActivated()) {
          long uid = uc.getClientUserId();
          if (uid > 0) ids.add(uid);
        }
      } catch (Throwable ignored) {}
    }
    return ids;
  }

  private static Set<Long> loadCachedBannedIds() {
    SharedPreferences sp = prefs();
    if (sp == null) return Collections.emptySet();
    String raw = sp.getString(KEY_BANNED_IDS, "");
    if (raw == null || raw.isEmpty()) return Collections.emptySet();
    Set<Long> set = new HashSet<>();
    for (String part : raw.split(",")) {
      String t = part.trim();
      if (t.isEmpty()) continue;
      try { set.add(Long.parseLong(t)); } catch (Throwable ignored) {}
    }
    return set;
  }

  private static String joinIds(Set<Long> ids) {
    if (ids == null || ids.isEmpty()) return "";
    StringBuilder sb = new StringBuilder();
    for (Long id : ids) {
      if (sb.length() > 0) sb.append(',');
      sb.append(id);
    }
    return sb.toString();
  }

  public static Set<Long> parseBannedIdsFromDoc(String rawDoc) {
    Set<Long> out = new HashSet<>();
    if (rawDoc == null || rawDoc.isEmpty()) return out;
    String cleaned = rawDoc.replace("\uFEFF", "");
    String[] lines = cleaned.split("\\r?\\n");
    for (String rawLine : lines) {
      if (rawLine == null) continue;
      String line = rawLine.trim();
      if (line.isEmpty()) continue;
      String lower = line.toLowerCase(Locale.US);
      if (lower.contains("t.me/") || lower.contains("telegram.me/") || lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("@")) {
        continue;
      }
      Matcher m = LINE_UID_PAT.matcher(line);
      if (m.find()) {
        try {
          long uid = Long.parseLong(m.group(1));
          if (uid > 0) out.add(uid);
        } catch (Throwable ignored) {}
      }
    }
    return out;
  }

  private static boolean anyMatch(Set<Long> active, Set<Long> banned) {
    if (active.isEmpty() || banned.isEmpty()) return false;
    for (Long uid : active) {
      if (banned.contains(uid)) return true;
    }
    return false;
  }

  /**
   * Called immediately when the Google Doc is successfully fetched over the network.
   * Updates the persistent offline cache and immediately enforces or lifts the ban screen.
   */
  public static void onDocFetched(final String rawDoc) {
    if (rawDoc == null) return;
    Set<Long> fetchedBans = parseBannedIdsFromDoc(rawDoc);
    Set<Long> activeIds = getActiveUserIds();
    SharedPreferences sp = prefs();
    boolean isBannedNow;
    if (!activeIds.isEmpty()) {
      isBannedNow = anyMatch(activeIds, fetchedBans);
    } else if (fetchedBans.isEmpty()) {
      isBannedNow = false;
    } else {
      isBannedNow = (sp != null) && sp.getBoolean(KEY_BAN_LOCKED, false);
    }

    if (sp != null) {
      sp.edit()
          .putString(KEY_BANNED_IDS, joinIds(fetchedBans))
          .putBoolean(KEY_BAN_LOCKED, isBannedNow)
          .commit();
    }
    bannedState = isBannedNow;
    initialized = true;

    DrgPluginManager.H.post(() -> {
      if (bannedState) {
        showBanOverlay(resolveActivity(null));
      } else {
        dismissBanOverlay();
      }
    });
  }

  /**
   * Checks cached offline ban state immediately (0ms) and triggers UI enforcement if needed.
   */
  public static void checkOfflineNow(final Activity activity) {
    if (activity != null) {
      lastActivityRef = new WeakReference<>(activity);
    }
    final SharedPreferences sp = prefs();
    boolean locked = (sp != null) && sp.getBoolean(KEY_BAN_LOCKED, false);
    bannedState = locked;
    initialized = true;

    if (locked) {
      DrgPluginManager.H.post(() -> showBanOverlay(resolveActivity(activity)));
    } else {
      DrgPluginManager.H.post(DrgAccessGuard::dismissBanOverlay);
      final Set<Long> cached = loadCachedBannedIds();
      if (!cached.isEmpty()) {
        new Thread(() -> {
          try {
            if (anyMatch(getActiveUserIds(), cached)) {
              bannedState = true;
              if (sp != null) sp.edit().putBoolean(KEY_BAN_LOCKED, true).apply();
              DrgPluginManager.H.post(() -> showBanOverlay(resolveActivity(activity)));
            }
          } catch (Throwable ignored) {}
        }).start();
      }
    }
  }

  public static void onActivityReady(final Activity activity) {
    checkOfflineNow(activity);
    DrgPluginManager.syncDocChannelAndJoinAll(true);
  }

  public static boolean isBanned() {
    if (!initialized) {
      checkOfflineNow(null);
    }
    return bannedState;
  }

  private static Activity resolveActivity(Activity preferred) {
    if (preferred != null && !preferred.isFinishing()) return preferred;
    Activity last = lastActivityRef.get();
    if (last != null && !last.isFinishing()) return last;
    if (LaunchActivity.instance != null && !LaunchActivity.instance.isFinishing()) {
      return LaunchActivity.instance;
    }
    return null;
  }

  private static void showBanOverlay(final Activity act) {
    if (!bannedState || act == null || act.isFinishing()) return;
    if (Build.VERSION.SDK_INT >= 17 && act.isDestroyed()) return;

    try {
      if (activeBanDialog != null && activeBanDialog.isShowing()) {
        // Ensure it belongs to the current live Activity window
        if (activeBanDialog.getOwnerActivity() == act) {
          scheduleRetry();
          return;
        }
        try { activeBanDialog.dismiss(); } catch (Throwable ignored) {}
        activeBanDialog = null;
      }

      final Dialog dlg = new Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
      dlg.setOwnerActivity(act);
      dlg.setCancelable(false);
      dlg.setCanceledOnTouchOutside(false);
      dlg.setOnKeyListener((dialog, keyCode, event) -> keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_SEARCH);

      FrameLayout root = new FrameLayout(act);
      root.setBackgroundColor(0xFF000000);
      root.setClickable(true);
      root.setFocusable(true);

      LinearLayout col = new LinearLayout(act);
      col.setOrientation(LinearLayout.VERTICAL);
      col.setGravity(Gravity.CENTER);
      col.setPadding(AndroidUtilities.dp(32), AndroidUtilities.dp(32), AndroidUtilities.dp(32), AndroidUtilities.dp(32));

      final int logoSz = AndroidUtilities.dp(146);
      final int framePad = AndroidUtilities.dp(14);
      final int frameSz = logoSz + framePad * 2;
      FrameLayout logoWrap = new FrameLayout(act);

      ImageView logo = new ImageView(act);
      logo.setImageResource(R.drawable.drg_intro_clean);
      logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
      logoWrap.addView(logo, new FrameLayout.LayoutParams(logoSz, logoSz, Gravity.CENTER));

      View logoContour = new View(act) {
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line1Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line2Paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rf1 = new android.graphics.RectF();
        private final android.graphics.RectF rf2 = new android.graphics.RectF();
        private final android.graphics.Matrix mat1 = new android.graphics.Matrix();
        private final android.graphics.Matrix mat2 = new android.graphics.Matrix();
        private android.graphics.SweepGradient grad1, grad2;
        private float lastCx = -1f, lastCy = -1f;
        {
          glowPaint.setStyle(Paint.Style.STROKE);
          glowPaint.setStrokeWidth(AndroidUtilities.dpf2(5.5f));
          line1Paint.setStyle(Paint.Style.STROKE);
          line1Paint.setStrokeWidth(AndroidUtilities.dpf2(2.4f));
          line2Paint.setStyle(Paint.Style.STROKE);
          line2Paint.setStrokeWidth(AndroidUtilities.dpf2(1.4f));
        }
        @Override
        protected void onDraw(Canvas c) {
          int w = getWidth(), h = getHeight();
          if (w <= 0 || h <= 0) return;
          float s = logoSz;
          float ox = (w - s) * 0.5f;
          float oy = (h - s) * 0.5f;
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
            grad1 = new android.graphics.SweepGradient(cx, cy, DrgEffects.DEEP_BLUE_COLORS, null);
            grad2 = new android.graphics.SweepGradient(cx, cy, DrgEffects.DEEP_BLUE_COLORS, null);
          }

          long now = android.os.SystemClock.uptimeMillis();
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

          if (isAttachedToWindow()) {
            postInvalidateDelayed(25L);
          }
        }
      };
      logoWrap.addView(logoContour, new FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

      LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(frameSz, frameSz);
      logoLp.bottomMargin = AndroidUtilities.dp(14);
      col.addView(logoWrap, logoLp);

      Drawable shimmerBrand = DrgStyle.makeShimmerLogoDrawable(28f, true);
      ImageView brandIv = new ImageView(act);
      brandIv.setImageDrawable(shimmerBrand);
      brandIv.setScaleType(ImageView.ScaleType.CENTER);
      int brandW = Math.max(AndroidUtilities.dp(160), shimmerBrand.getIntrinsicWidth() + AndroidUtilities.dp(16));
      int brandH = Math.max(AndroidUtilities.dp(38), shimmerBrand.getIntrinsicHeight() + AndroidUtilities.dp(8));
      LinearLayout.LayoutParams brandLp = new LinearLayout.LayoutParams(brandW, brandH);
      brandLp.bottomMargin = AndroidUtilities.dp(14);
      col.addView(brandIv, brandLp);

      TextView titleTv = new TextView(act);
      titleTv.setText(getLocalizedBannedTitle());
      titleTv.setTextColor(Color.WHITE);
      titleTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 24f);
      titleTv.setTypeface(DrgStyle.fontBold());
      titleTv.setGravity(Gravity.CENTER);
      col.addView(titleTv, new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

      root.addView(col, new FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));

      dlg.setContentView(root);
      Window win = dlg.getWindow();
      if (win != null) {
        win.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        if (Build.VERSION.SDK_INT >= 21) {
          win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
          win.setStatusBarColor(0xFF000000);
          win.setNavigationBarColor(0xFF000000);
        }
      }
      dlg.show();
      activeBanDialog = dlg;
      scheduleRetry();
    } catch (Throwable ignored) {}
  }

  private static void scheduleRetry() {
    DrgPluginManager.H.removeCallbacks(retrySyncRunner);
    DrgPluginManager.H.postDelayed(retrySyncRunner, 12000L);
  }

  private static void dismissBanOverlay() {
    DrgPluginManager.H.removeCallbacks(retrySyncRunner);
    if (activeBanDialog != null) {
      try {
        if (activeBanDialog.isShowing()) activeBanDialog.dismiss();
      } catch (Throwable ignored) {}
      activeBanDialog = null;
    }
  }
}
