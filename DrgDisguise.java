package org.telegram.messenger;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.text.InputType;
import android.text.TextUtils;
import android.text.method.PasswordTransformationMethod;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import androidx.core.content.FileProvider;
import org.json.JSONObject;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.LaunchActivity;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

public class DrgDisguise {
  public static final int REQ_PICK_ICON = 9147;
  private static final String PREF = "drg_global";
  private static final String K_ENABLED = "dg_enabled";
  private static final String K_NAME = "dg_name";
  private static final String K_PIN_HASH = "dg_pin_hash";
  private static final String K_NOTIF_ALLOWED = "dg_notif_allowed";
  private static final String K_DRAWER_ALIAS = "dg_drawer_alias";
  private static final String K_IS_CLONE = "dg_is_clone";
  private static final String K_CLONE_PKG = "dg_clone_pkg";
  private static final String K_CLEAR_CACHE_EXIT = "dg_clear_cache_exit";
  private static final String K_SEED_LOADED = "dg_seed_loaded";
  private static final String K_UNLOCKED = "dg_unlocked";
  private static final String RELOCK_PILL_TAG = "drg_relock_pill";
  private static final String ICON_FILE = "drg_disguise_icon.png";
  private static final String KEY_FILE = "drg_clone_key.bin";
  private static final String SHORTCUT_ID = "drg_disguise_launcher";
  private static final String OVERLAY_TAG = "drg_calc_gate_overlay";
  private static final String CALC_ALIAS = "org.telegram.messenger.DrgCalcIcon";

  private static volatile Boolean cachedUnlocked = null;
  private static volatile boolean pickingIcon = false;
  private static volatile boolean seedChecked = false;
  private static volatile boolean cloningInFlight = false;
  private static volatile File pendingInstallCloneApk = null;

  // Wizard transient state
  private static Bitmap pendingIconBmp = null;
  private static String pendingName = "";
  private static String pendingPin = "";
  private static boolean pendingNotifAllowed = false;
  private static boolean pendingSwitchDrawer = true;
  private static Runnable pendingIconPreviewCb = null;

  private static SharedPreferences sp() {
    Context c = ApplicationLoader.applicationContext;
    if (c == null && LaunchActivity.instance != null) c = LaunchActivity.instance.getApplicationContext();
    return c != null ? c.getSharedPreferences(PREF, 0) : null;
  }

  private static Context safeCtx(Context ctx) {
    if (ctx instanceof Activity && !((Activity) ctx).isFinishing()) return ctx;
    if (LaunchActivity.instance != null && !LaunchActivity.instance.isFinishing()) return LaunchActivity.instance;
    return ctx != null ? ctx : ApplicationLoader.applicationContext;
  }

  private static int textColor() {
    try { return Theme.isCurrentThemeDark() ? 0xFFFFFFFF : 0xFF1C232D; }
    catch (Throwable ignored) { return 0xFFFFFFFF; }
  }

  private static int subColor() {
    try { return Theme.isCurrentThemeDark() ? 0xFF9BA8B8 : 0xFF6B7785; }
    catch (Throwable ignored) { return 0xFF9BA8B8; }
  }

  private static int cardBg() {
    try { return Theme.isCurrentThemeDark() ? 0xFF141B24 : 0xFFF1F4F8; }
    catch (Throwable ignored) { return 0xFF141B24; }
  }

  public static void ensureCloneSeedLoaded(Context rawCtx) {
    if (seedChecked) return;
    Context c = rawCtx != null ? rawCtx : ApplicationLoader.applicationContext;
    if (c == null) return;
    seedChecked = true;
    try {
      SharedPreferences s = c.getSharedPreferences(PREF, 0);
      if (s.getBoolean(K_SEED_LOADED, false)) return;
      byte[] seedBytes = readAssetBytes(c, "drg_clone_seed.json");
      if (seedBytes == null || seedBytes.length == 0) return;
      JSONObject j = new JSONObject(new String(seedBytes, StandardCharsets.UTF_8));
      boolean isClone = j.optBoolean("is_clone", false);
      if (!isClone) return;
      SharedPreferences.Editor ed = s.edit();
      ed.putBoolean(K_SEED_LOADED, true);
      ed.putBoolean(K_IS_CLONE, true);
      ed.putBoolean(K_ENABLED, true);
      ed.putString(K_CLONE_PKG, j.optString("pkg", c.getPackageName()));
      ed.putString(K_NAME, j.optString("name", "Calculator"));
      ed.putString(K_PIN_HASH, j.optString("pin_hash", ""));
      ed.putBoolean(K_NOTIF_ALLOWED, j.optBoolean("notif_allowed", false));
      ed.putBoolean(K_CLEAR_CACHE_EXIT, j.optBoolean("clear_cache_exit", true));
      ed.putBoolean(K_UNLOCKED, false);
      ed.commit();
      cachedUnlocked = Boolean.FALSE;

      byte[] keyBytes = readAssetBytes(c, "drg_clone_key.bin");
      if (keyBytes != null && keyBytes.length > 0) {
        writeFileBytes(new File(c.getFilesDir(), KEY_FILE), keyBytes);
      }
      byte[] iconBytes = readAssetBytes(c, "drg_clone_icon.png");
      if (iconBytes != null && iconBytes.length > 0) {
        writeFileBytes(new File(c.getFilesDir(), ICON_FILE), iconBytes);
      }
      if (!j.optBoolean("notif_allowed", false)) {
        cancelAllNotificationsNow(c);
      }
      if (Build.VERSION.SDK_INT >= 25) {
        try {
          ShortcutManager sm = c.getSystemService(ShortcutManager.class);
          if (sm != null) sm.removeAllDynamicShortcuts();
        } catch (Throwable ignored) {}
      }
    } catch (Throwable ignored) {}
  }

  private static boolean isUnlockedState() {
    Boolean c = cachedUnlocked;
    if (c != null) return c;
    try {
      SharedPreferences s = sp();
      if (s != null) {
        boolean u = s.getBoolean(K_UNLOCKED, false);
        cachedUnlocked = u;
        return u;
      }
    } catch (Throwable ignored) {}
    return false;
  }

  private static void setUnlockedState(boolean unlocked) {
    cachedUnlocked = unlocked;
    try {
      SharedPreferences s = sp();
      if (s != null) s.edit().putBoolean(K_UNLOCKED, unlocked).commit();
    } catch (Throwable ignored) {}
  }

  public static void relockNow(final Context rawCtx) {
    setUnlockedState(false);
    try {
      if (isClearCacheOnExit()) {
        clearAllCacheNow(rawCtx != null ? rawCtx : ApplicationLoader.applicationContext);
      }
    } catch (Throwable ignored) {}
    LaunchActivity la = (rawCtx instanceof LaunchActivity) ? (LaunchActivity) rawCtx : LaunchActivity.instance;
    if (la != null) {
      AndroidUtilities.runOnUIThread(() -> {
        showGate(la);
        updateRelockPillVisibility(la.findViewById(android.R.id.content));
      });
    }
  }

  public static void attachRelockPill(final FrameLayout searchField) {
    if (searchField == null) return;
    try {
      View existing = searchField.findViewWithTag(RELOCK_PILL_TAG);
      if (existing != null) {
        updateSingleRelockPill(existing, searchField);
        return;
      }
      final Context ctx = searchField.getContext();
      final LinearLayout pill = new LinearLayout(ctx);
      pill.setTag(RELOCK_PILL_TAG);
      pill.setOrientation(LinearLayout.HORIZONTAL);
      pill.setGravity(Gravity.CENTER_VERTICAL);
      pill.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(3), AndroidUtilities.dp(9), AndroidUtilities.dp(3));

      GradientDrawable bg = new GradientDrawable();
      bg.setCornerRadius(AndroidUtilities.dp(14));
      bg.setColor(Theme.isCurrentThemeDark() ? 0x2A38BDF8 : 0x1E0284C7);
      bg.setStroke(AndroidUtilities.dp(1.2f), Theme.isCurrentThemeDark() ? 0xCC38BDF8 : 0xCC0284C7);
      pill.setBackground(bg);

      ImageView ic = new ImageView(ctx);
      ic.setImageDrawable(DrgIcons.makeSvg(DrgIcons.CHAT_LOCK, Theme.isCurrentThemeDark() ? 0xFF38BDF8 : 0xFF0284C7));
      LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(AndroidUtilities.dp(13), AndroidUtilities.dp(13));
      ilp.rightMargin = AndroidUtilities.dp(4);
      pill.addView(ic, ilp);

      TextView tv = new TextView(ctx);
      tv.setText(DrgLang.get("dg_relock_btn"));
      tv.setTextColor(Theme.isCurrentThemeDark() ? 0xFF7DD3FC : 0xFF0369A1);
      tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11f);
      tv.setTypeface(AndroidUtilities.bold());
      tv.setSingleLine(true);
      pill.addView(tv, new LinearLayout.LayoutParams(-2, -2));

      pill.setOnClickListener(v -> {
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        relockNow(ctx);
      });

      FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(-2, AndroidUtilities.dp(28), Gravity.END | Gravity.CENTER_VERTICAL);
      plp.rightMargin = AndroidUtilities.dp(8);
      searchField.addView(pill, plp);

      // Hide pill automatically while user types in search field
      for (int i = 0; i < searchField.getChildCount(); i++) {
        View ch = searchField.getChildAt(i);
        if (ch instanceof EditText) {
          ((EditText) ch).addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
              updateSingleRelockPill(pill, searchField);
            }
          });
          break;
        }
      }
      updateSingleRelockPill(pill, searchField);
    } catch (Throwable ignored) {}
  }

  private static void updateSingleRelockPill(View pill, FrameLayout searchField) {
    if (pill == null) return;
    boolean show = isEnabled() && !isGateLocked();
    if (show && searchField != null) {
      for (int i = 0; i < searchField.getChildCount(); i++) {
        View ch = searchField.getChildAt(i);
        if (ch instanceof EditText && ((EditText) ch).getText() != null && ((EditText) ch).getText().length() > 0) {
          show = false;
          break;
        }
      }
    }
    pill.setVisibility(show ? View.VISIBLE : View.GONE);
    if (show) pill.bringToFront();
  }

  private static void updateRelockPillVisibility(View root) {
    if (root == null) return;
    try {
      View p = root.findViewWithTag(RELOCK_PILL_TAG);
      if (p != null && p.getParent() instanceof FrameLayout) {
        updateSingleRelockPill(p, (FrameLayout) p.getParent());
      }
    } catch (Throwable ignored) {}
  }

  public static boolean isGateLocked() {
    ensureCloneSeedLoaded(null);
    try {
      return isEnabled() && !isUnlockedState();
    } catch (Throwable ignored) {
      return false;
    }
  }

  private static byte[] readAssetBytes(Context ctx, String assetName) {
    try (InputStream is = ctx.getAssets().open(assetName); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
      byte[] buf = new byte[8192];
      int r;
      while ((r = is.read(buf)) != -1) bos.write(buf, 0, r);
      return bos.toByteArray();
    } catch (Throwable ignored) {
      return null;
    }
  }

  private static byte[] readFileBytes(File f) {
    if (f == null || !f.exists() || !f.isFile()) return null;
    try (FileInputStream fis = new FileInputStream(f); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
      byte[] buf = new byte[8192];
      int r;
      while ((r = fis.read(buf)) != -1) bos.write(buf, 0, r);
      return bos.toByteArray();
    } catch (Throwable ignored) {
      return null;
    }
  }

  private static void writeFileBytes(File f, byte[] data) {
    try (FileOutputStream fos = new FileOutputStream(f)) {
      fos.write(data);
      fos.flush();
    } catch (Throwable ignored) {}
  }

  public static boolean isCloneApp() {
    ensureCloneSeedLoaded(null);
    try {
      SharedPreferences s = sp();
      return s != null && s.getBoolean(K_IS_CLONE, false);
    } catch (Throwable ignored) {
      return false;
    }
  }

  public static boolean isClearCacheOnExit() {
    ensureCloneSeedLoaded(null);
    try {
      SharedPreferences s = sp();
      return s != null && s.getBoolean(K_CLEAR_CACHE_EXIT, false);
    } catch (Throwable ignored) {
      return false;
    }
  }

  public static DrgApkCloner.CloneConfig buildCurrentCloneConfig(Context rawCtx) {
    Context c = rawCtx != null ? rawCtx : ApplicationLoader.applicationContext;
    if (c == null) return null;
    ensureCloneSeedLoaded(c);
    SharedPreferences s = c.getSharedPreferences(PREF, 0);
    if (!s.getBoolean(K_IS_CLONE, false)) return null;
    byte[] keyBytes = readFileBytes(new File(c.getFilesDir(), KEY_FILE));
    if (keyBytes == null || keyBytes.length == 0) keyBytes = readAssetBytes(c, "drg_clone_key.bin");
    if (keyBytes == null || keyBytes.length == 0) return null;
    byte[] iconBytes = readFileBytes(new File(c.getFilesDir(), ICON_FILE));
    if (iconBytes == null || iconBytes.length == 0) iconBytes = readAssetBytes(c, "drg_clone_icon.png");

    DrgApkCloner.CloneConfig cfg = new DrgApkCloner.CloneConfig();
    cfg.newPackageName = c.getPackageName();
    cfg.customName = getCustomName();
    cfg.pinHash = s.getString(K_PIN_HASH, "");
    cfg.notifAllowed = s.getBoolean(K_NOTIF_ALLOWED, false);
    cfg.clearCacheOnExit = s.getBoolean(K_CLEAR_CACHE_EXIT, true);
    cfg.iconPng256 = iconBytes;
    cfg.keyBundleBytes = keyBytes;
    return cfg;
  }

  @SuppressWarnings("deprecation")
  public static void clearAllCacheNow(final Context rawCtx) {
    final Context c = rawCtx != null ? rawCtx.getApplicationContext() : ApplicationLoader.applicationContext;
    if (c == null) return;
    try {
      AndroidUtilities.runOnUIThread(() -> {
        try { ImageLoader.getInstance().clearMemory(); } catch (Throwable ignored) {}
      });
    } catch (Throwable ignored) {}
    new Thread(() -> {
      try {
        // 1. Internal cache, code_cache, files/cache, and files/logs
        wipeDirContents(c.getCacheDir(), false);
        if (Build.VERSION.SDK_INT >= 21) {
          wipeDirContents(c.getCodeCacheDir(), false);
        }
        File filesCache = new File(c.getFilesDir(), "cache");
        boolean keepUpd = DrgUpdate.isDownloading() || cloningInFlight;
        wipeDirContents(filesCache, keepUpd);
        File internalLogs = new File(c.getFilesDir(), "logs");
        wipeDirContents(internalLogs, false);
        try { internalLogs.delete(); } catch (Throwable ignored) {}

        // 2. ALL Android/data/<pkg>/cache & Android/data/<pkg>/files/* (including Telegram & logs folders!)
        File[] extCaches = c.getExternalCacheDirs();
        if (extCaches != null) {
          for (File d : extCaches) wipeDirContents(d, false);
        } else {
          wipeDirContents(c.getExternalCacheDir(), false);
        }
        File[] extFiles = c.getExternalFilesDirs(null);
        if (extFiles != null) {
          for (File d : extFiles) wipeDirContents(d, false);
        } else {
          wipeDirContents(c.getExternalFilesDir(null), false);
        }

        // 3. ALL Android/media/<pkg>/* (removes visible Telegram media folders!)
        if (Build.VERSION.SDK_INT >= 21) {
          File[] extMedia = c.getExternalMediaDirs();
          if (extMedia != null) {
            for (File d : extMedia) wipeDirContents(d, false);
          }
        }

        // 4. Safety pass over all FileLoader app-scoped media directories
        int[] mediaTypes = new int[]{
            FileLoader.MEDIA_DIR_CACHE,
            FileLoader.MEDIA_DIR_IMAGE,
            FileLoader.MEDIA_DIR_AUDIO,
            FileLoader.MEDIA_DIR_VIDEO,
            FileLoader.MEDIA_DIR_DOCUMENT,
            FileLoader.MEDIA_DIR_FILES,
            FileLoader.MEDIA_DIR_STORIES
        };
        String pkgLow = c.getPackageName().toLowerCase(Locale.US);
        for (int t : mediaTypes) {
          try {
            File d = FileLoader.checkDirectory(t);
            if (d != null && d.exists()) {
              String p = d.getAbsolutePath().toLowerCase(Locale.US);
              if (p.contains(pkgLow)) {
                wipeDirContents(d, false);
              }
            }
          } catch (Throwable ignored) {}
        }
      } catch (Throwable ignored) {}
    }, "DrgClearCache").start();
  }

  private static void wipeDirContents(File dir, boolean keepActiveUpdates) {
    if (dir == null || !dir.exists() || !dir.isDirectory()) return;
    File[] children = dir.listFiles();
    if (children == null) return;
    long now = System.currentTimeMillis();
    for (File ch : children) {
      try {
        String n = ch.getName();
        if (keepActiveUpdates && (n.startsWith("DrgGram_update_") || n.startsWith("DrgClone_update_") || n.startsWith("DrgClone_install_"))) {
          continue;
        }
        if ((n.startsWith("DrgGram_update_") || n.startsWith("DrgClone_update_") || n.startsWith("DrgClone_install_"))
            && (now - ch.lastModified()) < 180_000L) {
          continue; // keep APK briefly while Android installer finishes reading it
        }
        if (ch.isDirectory()) {
          wipeDirContents(ch, false);
          ch.delete();
        } else {
          ch.delete();
        }
      } catch (Throwable ignored) {}
    }
  }

  public static boolean isEnabled() {
    ensureCloneSeedLoaded(null);
    try {
      SharedPreferences s = sp();
      return s != null && s.getBoolean(K_ENABLED, false) && !s.getString(K_PIN_HASH, "").isEmpty();
    } catch (Throwable ignored) {
      return false;
    }
  }

  public static boolean isDrawerDisguised() {
    try {
      SharedPreferences s = sp();
      return s != null && s.getBoolean(K_DRAWER_ALIAS, false);
    } catch (Throwable ignored) {
      return false;
    }
  }

  public static boolean isNotificationsAllowed() {
    try {
      SharedPreferences s = sp();
      return s == null || s.getBoolean(K_NOTIF_ALLOWED, true);
    } catch (Throwable ignored) {
      return true;
    }
  }

  public static boolean areNotificationsBlocked() {
    return isEnabled() && !isNotificationsAllowed();
  }

  public static String getCustomName() {
    SharedPreferences s = sp();
    String n = s != null ? s.getString(K_NAME, "") : "";
    return (n != null && !n.trim().isEmpty()) ? n.trim() : DrgPluginManager.tr("Калькулятор", "Калькулятор", "Calculator");
  }

  private static String sha256Pin(String pin) {
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      byte[] d = md.digest(("drg_dg_pin:" + pin).getBytes(StandardCharsets.UTF_8));
      StringBuilder sb = new StringBuilder(d.length * 2);
      for (byte b : d) sb.append(String.format(Locale.US, "%02x", b & 0xff));
      return sb.toString();
    } catch (Throwable t) {
      return String.valueOf(("drg_dg_pin:" + pin).hashCode());
    }
  }

  private static boolean verifyPin(String pin) {
    if (pin == null || pin.isEmpty()) return false;
    SharedPreferences s = sp();
    if (s == null) return false;
    String saved = s.getString(K_PIN_HASH, "");
    return !saved.isEmpty() && saved.equals(sha256Pin(pin));
  }

  private static File iconFile(Context ctx) {
    return new File(ctx.getFilesDir(), ICON_FILE);
  }

  private static Bitmap loadSavedIcon(Context ctx) {
    try {
      File f = iconFile(ctx);
      if (f.exists() && f.length() > 0) {
        return BitmapFactory.decodeFile(f.getAbsolutePath());
      }
    } catch (Throwable ignored) {}
    return null;
  }

  private static boolean saveIconBitmap(Context ctx, Bitmap bmp) {
    if (ctx == null || bmp == null) return false;
    try {
      Bitmap scaled = cropSquareAndRound(bmp, 256);
      FileOutputStream fos = new FileOutputStream(iconFile(ctx));
      scaled.compress(Bitmap.CompressFormat.PNG, 100, fos);
      fos.flush();
      fos.close();
      return true;
    } catch (Throwable ignored) {
      return false;
    }
  }

  private static Bitmap cropSquareAndRound(Bitmap src, int size) {
    int w = src.getWidth();
    int h = src.getHeight();
    int side = Math.min(w, h);
    int left = (w - side) / 2;
    int top = (h - side) / 2;
    Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(out);
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    Path clip = new Path();
    float rad = size * 0.20f;
    clip.addRoundRect(new RectF(0, 0, size, size), rad, rad, Path.Direction.CW);
    c.clipPath(clip);
    c.drawBitmap(src, new Rect(left, top, left + side, top + side), new Rect(0, 0, size, size), p);
    return out;
  }

  public static boolean handleStealthManageSpace(final Activity act) {
    if (act == null) return false;
    try {
      ensureCloneSeedLoaded(act);
      if (!isCloneApp() && !isEnabled()) return false;
      clearAllCacheNow(act);
      try {
        ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
          am.clearApplicationUserData();
        }
      } catch (Throwable ignored) {}
      try { act.finish(); } catch (Throwable ignored) {}
      return true;
    } catch (Throwable ignored) {
      return false;
    }
  }

  public static final int CALC_PRESET_COUNT = 10;

  public static Bitmap generateCalcPresetBitmap(int preset, int size) {
    // 10 distinct realistic calculator icons: {bg, screen, key, accent, text, style}
    // style: 0=2x2 classic, 1=2x2 rounded pills, 2=3x2 grid, 3=symbols (+ - x =)
    int[][] pal = new int[][]{
        {0xFF1A1D24, 0xFF2B313C, 0xFF3E4552, 0xFFFF9F0A, 0xFFFFFFFF, 3}, // 0: iOS Dark
        {0xFF0F2038, 0xFF1C3558, 0xFF24436D, 0xFF38BDF8, 0xFFE0F2FE, 3}, // 1: Material Blue
        {0xFF102420, 0xFF1A3A34, 0xFF224B43, 0xFF10B981, 0xFFECFDF5, 0}, // 2: Emerald Mint
        {0xFFF2F4F8, 0xFFDCE2EC, 0xFFE5EAF2, 0xFF2563EB, 0xFF1E293B, 3}, // 3: Classic Light
        {0xFF1F1812, 0xFF362A1F, 0xFF473729, 0xFFF59E0B, 0xFFFEF3C7, 2}, // 4: Amber Studio
        {0xFF121214, 0xFF242428, 0xFF303036, 0xFFFFFFFF, 0xFF121214, 1}, // 5: Minimal Mono
        {0xFF2D312E, 0xFF9BAA88, 0xFF424743, 0xFFEF4444, 0xFF1D2418, 2}, // 6: Retro Pocket LCD
        {0xFF1A1230, 0xFF2D2052, 0xFF3B2B6B, 0xFFA78BFA, 0xFFF5F3FF, 3}, // 7: Violet Neon
        {0xFF1F242D, 0xFF313947, 0xFF3F495A, 0xFFFB7185, 0xFFFFF1F2, 1}, // 8: Coral Flat
        {0xFF23272E, 0xFF171A1F, 0xFF363C47, 0xFF22D3EE, 0xFFECFEFF, 2}  // 9: Graphite Pro
    };
    int idx = Math.max(0, Math.min(pal.length - 1, preset));
    int bgCol = pal[idx][0], scrCol = pal[idx][1], keyCol = pal[idx][2];
    int accCol = pal[idx][3], symCol = pal[idx][4], style = pal[idx][5];

    Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(out);
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setColor(bgCol);
    c.drawRoundRect(new RectF(0, 0, size, size), size * 0.22f, size * 0.22f, p);

    // Top display bar
    p.setColor(scrCol);
    float padX = size * 0.14f;
    float scrTop = size * 0.14f;
    float scrBot = size * 0.37f;
    c.drawRoundRect(new RectF(padX, scrTop, size - padX, scrBot), size * 0.06f, size * 0.06f, p);

    // Subtle digits line on display for Retro/Light/Blue icons
    Paint dp = new Paint(Paint.ANTI_ALIAS_FLAG);
    dp.setColor(idx == 3 || idx == 6 ? 0x66000000 : 0x55FFFFFF);
    dp.setStrokeWidth(size * 0.025f);
    dp.setStrokeCap(Paint.Cap.ROUND);
    float dy = (scrTop + scrBot) / 2f;
    c.drawLine(size * 0.56f, dy, size * 0.78f, dy, dp);

    if (style == 2) {
      // 3x2 grid of crisp rounded keys
      float gap = size * 0.05f;
      float bw = (size * 0.72f - gap * 2f) / 3f;
      float bh = (size * 0.43f - gap) / 2f;
      float x0 = padX;
      float y0 = size * 0.44f;
      for (int row = 0; row < 2; row++) {
        for (int col = 0; col < 3; col++) {
          boolean isEq = (row == 1 && col == 2);
          p.setColor(isEq ? accCol : keyCol);
          float l = x0 + col * (bw + gap);
          float t = y0 + row * (bh + gap);
          c.drawRoundRect(new RectF(l, t, l + bw, t + bh), size * 0.05f, size * 0.05f, p);
        }
      }
    } else {
      // 2x2 large key layout
      float gap = size * 0.06f;
      float bw = (size * 0.72f - gap) / 2f;
      float bh = (size * 0.43f - gap) / 2f;
      float x0 = padX;
      float y0 = size * 0.44f;
      float kRad = style == 1 ? Math.min(bw, bh) * 0.45f : size * 0.055f;

      RectF r00 = new RectF(x0, y0, x0 + bw, y0 + bh);
      RectF r10 = new RectF(x0 + bw + gap, y0, x0 + bw * 2 + gap, y0 + bh);
      RectF r01 = new RectF(x0, y0 + bh + gap, x0 + bw, y0 + bh * 2 + gap);
      RectF r11 = new RectF(x0 + bw + gap, y0 + bh + gap, x0 + bw * 2 + gap, y0 + bh * 2 + gap);

      p.setColor(keyCol);
      c.drawRoundRect(r00, kRad, kRad, p);
      c.drawRoundRect(r10, kRad, kRad, p);
      c.drawRoundRect(r01, kRad, kRad, p);
      p.setColor(accCol);
      c.drawRoundRect(r11, kRad, kRad, p);

      if (style == 3 || style == 1) {
        // Draw crisp +, -, x, = symbols on the 4 keys
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setStrokeWidth(size * 0.036f);
        sp.setStrokeCap(Paint.Cap.ROUND);
        float d = bw * 0.24f;
        // +
        sp.setColor(idx == 3 ? 0xFF334155 : 0xCCFFFFFF);
        c.drawLine(r00.centerX() - d, r00.centerY(), r00.centerX() + d, r00.centerY(), sp);
        c.drawLine(r00.centerX(), r00.centerY() - d, r00.centerX(), r00.centerY() + d, sp);
        // -
        c.drawLine(r10.centerX() - d, r10.centerY(), r10.centerX() + d, r10.centerY(), sp);
        // x
        float dx = d * 0.78f;
        c.drawLine(r01.centerX() - dx, r01.centerY() - dx, r01.centerX() + dx, r01.centerY() + dx, sp);
        c.drawLine(r01.centerX() - dx, r01.centerY() + dx, r01.centerX() + dx, r01.centerY() - dx, sp);
        // =
        sp.setColor(symCol);
        c.drawLine(r11.centerX() - d, r11.centerY() - d * 0.42f, r11.centerX() + d, r11.centerY() - d * 0.42f, sp);
        c.drawLine(r11.centerX() - d, r11.centerY() + d * 0.42f, r11.centerX() + d, r11.centerY() + d * 0.42f, sp);
      }
    }
    return out;
  }

  private static Bitmap createFallbackCalcBitmap(int size) {
    return generateCalcPresetBitmap(0, size);
  }

  public static void cancelAllNotificationsNow(Context rawCtx) {
    try {
      Context c = rawCtx != null ? rawCtx : ApplicationLoader.applicationContext;
      if (c == null) return;
      NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
      if (nm != null) nm.cancelAll();
    } catch (Throwable ignored) {}
  }

  public static void setDrawerDisguised(Context rawCtx, boolean enableCalc) {
    try {
      Context c = rawCtx != null ? rawCtx.getApplicationContext() : ApplicationLoader.applicationContext;
      if (c == null) return;
      String pkg = c.getPackageName();
      PackageManager pm = c.getPackageManager();
      for (int i = 1; i <= 6; i++) {
        try {
          ComponentName cn = new ComponentName(pkg, "org.telegram.messenger.DrgIcon" + i);
          int state = (!enableCalc && i == 1)
              ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
              : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
          pm.setComponentEnabledSetting(cn, state, PackageManager.DONT_KILL_APP);
        } catch (Throwable ignored) {}
      }
      ComponentName calcCn = new ComponentName(pkg, CALC_ALIAS);
      pm.setComponentEnabledSetting(calcCn,
          enableCalc ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
          PackageManager.DONT_KILL_APP);
      SharedPreferences s = sp();
      if (s != null) s.edit().putBoolean(K_DRAWER_ALIAS, enableCalc).apply();
    } catch (Throwable ignored) {}
  }

  public static void pinCustomShortcut(Context rawCtx) {
    try {
      Context c = rawCtx != null ? rawCtx : ApplicationLoader.applicationContext;
      if (c == null) return;
      String label = getCustomName();
      Bitmap bmp = loadSavedIcon(c);
      if (bmp == null) bmp = createFallbackCalcBitmap(256);

      String pkg = c.getPackageName();
      Intent launch = new Intent(Intent.ACTION_MAIN);
      launch.addCategory(Intent.CATEGORY_LAUNCHER);
      launch.setComponent(new ComponentName(pkg, isDrawerDisguised() ? CALC_ALIAS : "org.telegram.messenger.DrgIcon1"));
      launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

      if (Build.VERSION.SDK_INT >= 26) {
        ShortcutManager sm = c.getSystemService(ShortcutManager.class);
        if (sm != null && sm.isRequestPinShortcutSupported()) {
          ShortcutInfo info = new ShortcutInfo.Builder(c, SHORTCUT_ID + "_" + System.currentTimeMillis())
              .setShortLabel(label)
              .setLongLabel(label)
              .setIcon(Icon.createWithBitmap(bmp))
              .setIntent(launch)
              .build();
          sm.requestPinShortcut(info, null);
          DrgPluginManager.toast(DrgLang.get("dg_shortcut_sent"));
          return;
        }
      }
      Intent add = new Intent("com.android.launcher.action.INSTALL_SHORTCUT");
      add.putExtra(Intent.EXTRA_SHORTCUT_INTENT, launch);
      add.putExtra(Intent.EXTRA_SHORTCUT_NAME, label);
      add.putExtra(Intent.EXTRA_SHORTCUT_ICON, bmp);
      add.putExtra("duplicate", false);
      c.sendBroadcast(add);
      DrgPluginManager.toast(DrgLang.get("dg_shortcut_sent"));
    } catch (Throwable t) {
      DrgPluginManager.toast("Error: " + t.getMessage());
    }
  }

  public static void disableDisguise(Context rawCtx) {
    Context c = safeCtx(rawCtx);
    try {
      SharedPreferences s = sp();
      if (s != null) {
        s.edit()
            .putBoolean(K_ENABLED, false)
            .remove(K_PIN_HASH)
            .putBoolean(K_NOTIF_ALLOWED, true)
            .putBoolean(K_CLEAR_CACHE_EXIT, false)
            .apply();
      }
      if (!isCloneApp()) setDrawerDisguised(c, false);
      setUnlockedState(true);
      if (LaunchActivity.instance != null) {
        hideGate(LaunchActivity.instance);
        updateRelockPillVisibility(LaunchActivity.instance.findViewById(android.R.id.content));
      }
      DrgPluginManager.toast(DrgLang.get("dg_disabled_toast"));
    } catch (Throwable ignored) {}
  }

  // ==================== ACTIVITY RESULT FOR GALLERY PICKER ====================

  public static boolean onActivityResult(Activity activity, int requestCode, int resultCode, Intent data) {
    if (requestCode != REQ_PICK_ICON) return false;
    pickingIcon = false;
    setUnlockedState(true);
    try {
      if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
        Uri uri = data.getData();
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = activity.getContentResolver().openInputStream(uri)) {
          BitmapFactory.decodeStream(is, null, bounds);
        }
        int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
        int sample = 1;
        while (maxSide / sample > 1024) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap loaded = null;
        try (InputStream is2 = activity.getContentResolver().openInputStream(uri)) {
          loaded = BitmapFactory.decodeStream(is2, null, opts);
        }
        if (loaded != null) {
          pendingIconBmp = cropSquareAndRound(loaded, 256);
          if (pendingIconPreviewCb != null) {
            final Runnable cb = pendingIconPreviewCb;
            AndroidUtilities.runOnUIThread(cb);
          }
        }
      }
    } catch (Throwable t) {
      DrgPluginManager.toast("Image error: " + t.getMessage());
    }
    return true;
  }

  // ==================== MENU / WIZARD UI ====================

  private static View buildStepBanner(Context ctx, String stepTitle, String desc) {
    LinearLayout box = new LinearLayout(ctx);
    box.setOrientation(LinearLayout.VERTICAL);
    GradientDrawable bg = new GradientDrawable();
    bg.setCornerRadius(AndroidUtilities.dp(12));
    bg.setColor(Theme.isCurrentThemeDark() ? 0x2238BDF8 : 0x1638BDF8);
    bg.setStroke(AndroidUtilities.dp(1), 0x4438BDF8);
    box.setBackground(bg);
    box.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));

    TextView st = new TextView(ctx);
    st.setText(stepTitle);
    st.setTextColor(0xFF38BDF8);
    st.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
    st.setTypeface(AndroidUtilities.bold());
    box.addView(st);

    TextView d = new TextView(ctx);
    d.setText(desc);
    d.setTextColor(textColor());
    d.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
    d.setLineSpacing(AndroidUtilities.dp(2), 1f);
    d.setPadding(0, AndroidUtilities.dp(4), 0, 0);
    box.addView(d);
    return box;
  }

  private static TextView buildActionPill(Context ctx, String text, int bgColor, int fgColor) {
    TextView tv = new TextView(ctx);
    tv.setText(text);
    tv.setTextColor(fgColor);
    tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
    tv.setTypeface(AndroidUtilities.bold());
    tv.setGravity(Gravity.CENTER);
    GradientDrawable bg = new GradientDrawable();
    bg.setCornerRadius(AndroidUtilities.dp(12));
    bg.setColor(bgColor);
    tv.setBackground(bg);
    tv.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(11), AndroidUtilities.dp(14), AndroidUtilities.dp(11));
    return tv;
  }

  public static void openDisguiseMenu(final Context rawCtx) {
    final Context ctx = safeCtx(rawCtx);
    if (ctx == null) return;
    if (!isEnabled()) {
      startWizard(ctx);
      return;
    }
    showManageDialog(ctx);
  }

  private static void showManageDialog(final Context ctx) {
    ScrollView sv = new ScrollView(ctx);
    LinearLayout root = new LinearLayout(ctx);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(8), AndroidUtilities.dp(18), AndroidUtilities.dp(8));
    sv.addView(root);

    LinearLayout header = new LinearLayout(ctx);
    header.setOrientation(LinearLayout.HORIZONTAL);
    header.setGravity(Gravity.CENTER_VERTICAL);
    GradientDrawable hbg = new GradientDrawable();
    hbg.setCornerRadius(AndroidUtilities.dp(14));
    hbg.setColor(cardBg());
    header.setBackground(hbg);
    header.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));

    ImageView icv = new ImageView(ctx);
    Bitmap saved = loadSavedIcon(ctx);
    icv.setImageBitmap(saved != null ? saved : createFallbackCalcBitmap(128));
    header.addView(icv, new LinearLayout.LayoutParams(AndroidUtilities.dp(48), AndroidUtilities.dp(48)));

    LinearLayout infoCol = new LinearLayout(ctx);
    infoCol.setOrientation(LinearLayout.VERTICAL);
    LinearLayout.LayoutParams iclp = new LinearLayout.LayoutParams(0, -2, 1f);
    iclp.leftMargin = AndroidUtilities.dp(12);
    TextView nm = new TextView(ctx);
    nm.setText(getCustomName());
    nm.setTextColor(textColor());
    nm.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
    nm.setTypeface(AndroidUtilities.bold());
    infoCol.addView(nm);
    TextView st = new TextView(ctx);
    st.setText(DrgLang.get("dg_status_active") + " • " +
        (isNotificationsAllowed() ? DrgLang.get("dg_notif_on_short") : DrgLang.get("dg_notif_off_short")));
    st.setTextColor(0xFF2ECC71);
    st.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
    infoCol.addView(st);
    header.addView(infoCol, iclp);
    root.addView(header);

    final AlertDialog[] dlgRef = new AlertDialog[1];

    String[] labels = new String[]{
        DrgLang.get("dg_btn_repin"),
        DrgLang.get("dg_btn_reconfig"),
        isDrawerDisguised() ? DrgLang.get("dg_btn_drawer_show") : DrgLang.get("dg_btn_drawer_hide"),
        isNotificationsAllowed() ? DrgLang.get("dg_btn_notif_block") : DrgLang.get("dg_btn_notif_allow"),
        DrgLang.get("dg_btn_disable")
    };
    int[] colors = new int[]{textColor(), textColor(), 0xFF38BDF8, 0xFFF59E0B, 0xFFE74C3C};
    for (int i = 0; i < labels.length; i++) {
      final int idx = i;
      TextView row = new TextView(ctx);
      row.setText(labels[i]);
      row.setTextColor(colors[i]);
      row.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
      row.setTypeface(idx == 4 ? AndroidUtilities.bold() : Typeface.DEFAULT);
      row.setBackground(Theme.getSelectorDrawable(false));
      row.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(13), AndroidUtilities.dp(10), AndroidUtilities.dp(13));
      row.setOnClickListener(v -> {
        if (dlgRef[0] != null) try { dlgRef[0].dismiss(); } catch (Throwable ignored) {}
        if (idx == 0) {
          pinCustomShortcut(ctx);
        } else if (idx == 1) {
          startWizard(ctx);
        } else if (idx == 2) {
          boolean next = !isDrawerDisguised();
          setDrawerDisguised(ctx, next);
          DrgPluginManager.toast(next ? DrgLang.get("dg_drawer_hidden_toast") : DrgLang.get("dg_drawer_shown_toast"));
        } else if (idx == 3) {
          boolean allow = !isNotificationsAllowed();
          SharedPreferences s = sp();
          if (s != null) s.edit().putBoolean(K_NOTIF_ALLOWED, allow).apply();
          if (!allow) cancelAllNotificationsNow(ctx);
          DrgPluginManager.toast(allow ? DrgLang.get("dg_notif_on_short") : DrgLang.get("dg_notif_off_short"));
        } else if (idx == 4) {
          disableDisguise(ctx);
        }
      });
      root.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("pl_disguise"));
    b.setView(sv);
    b.setNegativeButton(DrgPluginManager.tgStr("Close", "Закрити", "Закрыть", "Close"), null);
    dlgRef[0] = b.create();
    dlgRef[0].show();
  }

  public static void startWizard(final Context rawCtx) {
    final Context ctx = safeCtx(rawCtx);
    if (ctx == null) return;
    pendingIconBmp = loadSavedIcon(ctx);
    pendingName = getCustomName();
    pendingPin = "";
    pendingNotifAllowed = isNotificationsAllowed();
    pendingSwitchDrawer = true;
    showStep1Icon(ctx);
  }

  // Step 1/4: Choose from 10 built-in calculator icons
  private static void showStep1Icon(final Context ctx) {
    ScrollView sv = new ScrollView(ctx);
    LinearLayout root = new LinearLayout(ctx);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(6), AndroidUtilities.dp(16), AndroidUtilities.dp(6));
    sv.addView(root);

    root.addView(buildStepBanner(ctx, DrgLang.get("dg_s1_title"), DrgLang.get("dg_s1_desc")));

    final int[] selectedIdx = {0};
    final Bitmap[] presets = new Bitmap[CALC_PRESET_COUNT];
    for (int i = 0; i < CALC_PRESET_COUNT; i++) {
      presets[i] = generateCalcPresetBitmap(i, 256);
    }
    pendingIconBmp = presets[0];

    final FrameLayout[] frames = new FrameLayout[CALC_PRESET_COUNT];
    final Runnable refreshSel = () -> {
      for (int i = 0; i < CALC_PRESET_COUNT; i++) {
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(AndroidUtilities.dp(14));
        if (i == selectedIdx[0]) {
          ring.setColor(0x2838BDF8);
          ring.setStroke(AndroidUtilities.dp(2.5f), 0xFF38BDF8);
        } else {
          ring.setColor(0x00000000);
          ring.setStroke(AndroidUtilities.dp(1), 0x22888888);
        }
        frames[i].setBackground(ring);
      }
    };

    // 2 rows x 5 columns grid of 10 calculator icons
    for (int row = 0; row < 2; row++) {
      LinearLayout rowLl = new LinearLayout(ctx);
      rowLl.setOrientation(LinearLayout.HORIZONTAL);
      rowLl.setGravity(Gravity.CENTER);
      LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
      rlp.topMargin = AndroidUtilities.dp(row == 0 ? 14 : 8);
      for (int col = 0; col < 5; col++) {
        final int idx = row * 5 + col;
        FrameLayout cell = new FrameLayout(ctx);
        cell.setPadding(AndroidUtilities.dp(5), AndroidUtilities.dp(5), AndroidUtilities.dp(5), AndroidUtilities.dp(5));
        ImageView iv = new ImageView(ctx);
        iv.setImageBitmap(presets[idx]);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cell.addView(iv, new FrameLayout.LayoutParams(AndroidUtilities.dp(46), AndroidUtilities.dp(46), Gravity.CENTER));
        cell.setOnClickListener(v -> {
          v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
          selectedIdx[0] = idx;
          pendingIconBmp = presets[idx];
          refreshSel.run();
        });
        frames[idx] = cell;
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, AndroidUtilities.dp(58), 1f);
        clp.leftMargin = AndroidUtilities.dp(2);
        clp.rightMargin = AndroidUtilities.dp(2);
        rowLl.addView(cell, clp);
      }
      root.addView(rowLl, rlp);
    }
    refreshSel.run();

    TextView hint = new TextView(ctx);
    hint.setText(DrgLang.get("dg_s1_note"));
    hint.setTextColor(subColor());
    hint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
    hint.setGravity(Gravity.CENTER);
    hint.setPadding(0, AndroidUtilities.dp(12), 0, AndroidUtilities.dp(2));
    root.addView(hint);

    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("pl_disguise"));
    b.setView(sv);
    b.setPositiveButton(DrgLang.get("dg_next"), (d, w) -> {
      pendingIconBmp = presets[selectedIdx[0]];
      pendingIconPreviewCb = null;
      showStep2Name(ctx);
    });
    b.setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), (d, w) -> pendingIconPreviewCb = null);
    b.create().show();
  }

  // Step 2/4: App name
  private static void showStep2Name(final Context ctx) {
    LinearLayout root = new LinearLayout(ctx);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(6), AndroidUtilities.dp(18), AndroidUtilities.dp(6));

    root.addView(buildStepBanner(ctx, DrgLang.get("dg_s2_title"), DrgLang.get("dg_s2_desc")));

    final EditText et = new EditText(ctx);
    GradientDrawable ebg = new GradientDrawable();
    ebg.setCornerRadius(AndroidUtilities.dp(12));
    ebg.setColor(cardBg());
    ebg.setStroke(AndroidUtilities.dp(1), Theme.isCurrentThemeDark() ? 0x33FFFFFF : 0x22000000);
    et.setBackground(ebg);
    et.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));
    et.setText(pendingName);
    et.setSelection(et.getText().length());
    et.setHint(DrgLang.get("dg_name_hint"));
    et.setHintTextColor(subColor());
    et.setTextColor(textColor());
    et.setSingleLine(true);
    et.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
    LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(46));
    elp.topMargin = AndroidUtilities.dp(14);
    root.addView(et, elp);

    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("pl_disguise"));
    b.setView(root);
    b.setPositiveButton(DrgLang.get("dg_next"), null);
    b.setNegativeButton(DrgLang.get("dg_back"), (d, w) -> showStep1Icon(ctx));
    final AlertDialog dlg = b.create();
    dlg.setOnShowListener(di -> {
      try {
        TextView pos = (TextView) dlg.getButton(AlertDialog.BUTTON_POSITIVE);
        if (pos != null) {
          pos.setOnClickListener(v -> {
            String name = et.getText() != null ? et.getText().toString().trim() : "";
            if (name.isEmpty()) {
              DrgPluginManager.toast(DrgLang.get("dg_name_empty"));
              return;
            }
            pendingName = name;
            AndroidUtilities.hideKeyboard(et);
            try { dlg.dismiss(); } catch (Throwable ignored) {}
            showStep3Password(ctx);
          });
        }
      } catch (Throwable ignored) {}
    });
    dlg.show();
    et.post(() -> AndroidUtilities.showKeyboard(et));
  }

  // Step 3/4: Calculator password
  private static void showStep3Password(final Context ctx) {
    LinearLayout root = new LinearLayout(ctx);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(6), AndroidUtilities.dp(18), AndroidUtilities.dp(6));

    root.addView(buildStepBanner(ctx, DrgLang.get("dg_s3_title"), DrgLang.get("dg_s3_desc")));

    final EditText et1 = new EditText(ctx);
    final EditText et2 = new EditText(ctx);
    for (int i = 0; i < 2; i++) {
      EditText et = i == 0 ? et1 : et2;
      GradientDrawable ebg = new GradientDrawable();
      ebg.setCornerRadius(AndroidUtilities.dp(12));
      ebg.setColor(cardBg());
      ebg.setStroke(AndroidUtilities.dp(1), Theme.isCurrentThemeDark() ? 0x33FFFFFF : 0x22000000);
      et.setBackground(ebg);
      et.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));
      et.setHint(i == 0 ? DrgLang.get("dg_pin_hint") : DrgLang.get("lock_confirm"));
      et.setHintTextColor(subColor());
      et.setTextColor(textColor());
      et.setSingleLine(true);
      et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
      et.setTransformationMethod(PasswordTransformationMethod.getInstance());
      et.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
      LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(46));
      elp.topMargin = AndroidUtilities.dp(i == 0 ? 14 : 10);
      root.addView(et, elp);
    }

    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("pl_disguise"));
    b.setView(root);
    b.setPositiveButton(DrgLang.get("dg_next"), null);
    b.setNegativeButton(DrgLang.get("dg_back"), (d, w) -> showStep2Name(ctx));
    final AlertDialog dlg = b.create();
    dlg.setOnShowListener(di -> {
      try {
        TextView pos = (TextView) dlg.getButton(AlertDialog.BUTTON_POSITIVE);
        if (pos != null) {
          pos.setOnClickListener(v -> {
            String p1 = et1.getText() != null ? et1.getText().toString().trim() : "";
            String p2 = et2.getText() != null ? et2.getText().toString().trim() : "";
            if (p1.isEmpty() || !p1.matches("^[0-9]+$")) {
              DrgPluginManager.toast(DrgLang.get("dg_pin_invalid"));
              return;
            }
            if (!p1.equals(p2)) {
              DrgPluginManager.toast(DrgLang.get("lock_mismatch"));
              return;
            }
            pendingPin = p1;
            AndroidUtilities.hideKeyboard(et2);
            try { dlg.dismiss(); } catch (Throwable ignored) {}
            showStep4Notifications(ctx);
          });
        }
      } catch (Throwable ignored) {}
    });
    dlg.show();
    et1.post(() -> AndroidUtilities.showKeyboard(et1));
  }

  // Step 4/4: Notifications + Drawer icon choice
  private static void showStep4Notifications(final Context ctx) {
    LinearLayout root = new LinearLayout(ctx);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(6), AndroidUtilities.dp(18), AndroidUtilities.dp(6));

    root.addView(buildStepBanner(ctx, DrgLang.get("dg_s4_title"), DrgLang.get("dg_s4_desc")));

    final boolean[] blockAll = {!pendingNotifAllowed};
    final LinearLayout optBlock = new LinearLayout(ctx);
    final LinearLayout optAllow = new LinearLayout(ctx);
    final ImageView chkBlock = new ImageView(ctx);
    final ImageView chkAllow = new ImageView(ctx);

    final Runnable refreshOpts = () -> {
      GradientDrawable bgB = new GradientDrawable();
      bgB.setCornerRadius(AndroidUtilities.dp(12));
      bgB.setColor(cardBg());
      bgB.setStroke(AndroidUtilities.dp(blockAll[0] ? 2 : 1), blockAll[0] ? 0xFFE74C3C : 0x22888888);
      optBlock.setBackground(bgB);
      chkBlock.setVisibility(blockAll[0] ? View.VISIBLE : View.INVISIBLE);

      GradientDrawable bgA = new GradientDrawable();
      bgA.setCornerRadius(AndroidUtilities.dp(12));
      bgA.setColor(cardBg());
      bgA.setStroke(AndroidUtilities.dp(!blockAll[0] ? 2 : 1), !blockAll[0] ? 0xFF2ECC71 : 0x22888888);
      optAllow.setBackground(bgA);
      chkAllow.setVisibility(!blockAll[0] ? View.VISIBLE : View.INVISIBLE);
    };

    LinearLayout[] opts = new LinearLayout[]{optBlock, optAllow};
    ImageView[] chks = new ImageView[]{chkBlock, chkAllow};
    String[] titles = new String[]{DrgLang.get("dg_notif_block_opt"), DrgLang.get("dg_notif_allow_opt")};
    int[] chkCols = new int[]{0xFFE74C3C, 0xFF2ECC71};

    for (int i = 0; i < 2; i++) {
      final boolean isBlock = i == 0;
      LinearLayout row = opts[i];
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12));
      TextView tv = new TextView(ctx);
      tv.setText(titles[i]);
      tv.setTextColor(textColor());
      tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
      row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
      chks[i].setImageDrawable(DrgIcons.makeSvg(DrgIcons.CHECK, chkCols[i]));
      row.addView(chks[i], new LinearLayout.LayoutParams(AndroidUtilities.dp(20), AndroidUtilities.dp(20)));
      row.setOnClickListener(v -> {
        blockAll[0] = isBlock;
        refreshOpts.run();
      });
      LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
      rlp.topMargin = AndroidUtilities.dp(i == 0 ? 14 : 8);
      root.addView(row, rlp);
    }
    refreshOpts.run();

    // Toggle for clearing cache on every exit (always ON by default for clones)
    LinearLayout clearRow = new LinearLayout(ctx);
    clearRow.setOrientation(LinearLayout.HORIZONTAL);
    clearRow.setGravity(Gravity.CENTER_VERTICAL);
    clearRow.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(12), AndroidUtilities.dp(4), AndroidUtilities.dp(2));
    TextView ctv = new TextView(ctx);
    ctv.setText(DrgLang.get("dg_clear_cache_opt"));
    ctv.setTextColor(textColor());
    ctv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
    clearRow.addView(ctv, new LinearLayout.LayoutParams(0, -2, 1f));
    final Switch swClear = new Switch(ctx);
    swClear.setChecked(true);
    try {
      if (Build.VERSION.SDK_INT >= 23) {
        int[][] states = new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}};
        swClear.setThumbTintList(new ColorStateList(states, new int[]{0xFF2ECC71, 0xFFB0B8C4}));
        swClear.setTrackTintList(new ColorStateList(states, new int[]{0x662ECC71, 0x44888888}));
      }
    } catch (Throwable ignored) {}
    clearRow.addView(swClear);
    root.addView(clearRow);

    // Clone mode info banner (parallel APK with real icon/name + auto-update + clear cache + can delete old app)
    LinearLayout cloneNoteBox = new LinearLayout(ctx);
    cloneNoteBox.setOrientation(LinearLayout.VERTICAL);
    GradientDrawable cnbg = new GradientDrawable();
    cnbg.setCornerRadius(AndroidUtilities.dp(12));
    cnbg.setColor(Theme.isCurrentThemeDark() ? 0x222ECC71 : 0x162ECC71);
    cnbg.setStroke(AndroidUtilities.dp(1), 0x552ECC71);
    cloneNoteBox.setBackground(cnbg);
    cloneNoteBox.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));
    TextView cntv = new TextView(ctx);
    cntv.setText(DrgLang.get("dg_clone_note"));
    cntv.setTextColor(Theme.isCurrentThemeDark() ? 0xFFA7F3D0 : 0xFF065F46);
    cntv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.2f);
    cntv.setLineSpacing(AndroidUtilities.dp(2), 1f);
    cloneNoteBox.addView(cntv);
    LinearLayout.LayoutParams cnlp = new LinearLayout.LayoutParams(-1, -2);
    cnlp.topMargin = AndroidUtilities.dp(10);
    root.addView(cloneNoteBox, cnlp);

    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("pl_disguise"));
    b.setView(root);
    b.setPositiveButton(DrgLang.get("dg_create_clone_btn"), (d, w) -> {
      pendingNotifAllowed = !blockAll[0];
      boolean clearOnExit = swClear.isChecked();
      startCreateCloneApk(ctx, clearOnExit);
    });
    b.setNegativeButton(DrgLang.get("dg_back"), (d, w) -> showStep3Password(ctx));
    b.create().show();
  }

  private static void startCreateCloneApk(final Context rawCtx, final boolean clearOnExit) {
    final Context ctx = safeCtx(rawCtx);
    final Activity act = (ctx instanceof Activity) ? (Activity) ctx : LaunchActivity.instance;
    if (act == null || act.isFinishing()) return;
    if (cloningInFlight) return;
    cloningInFlight = true;

    LinearLayout box = new LinearLayout(act);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(14), AndroidUtilities.dp(20), AndroidUtilities.dp(14));
    final TextView stageTv = new TextView(act);
    stageTv.setText(DrgLang.get("dg_cl_step_read"));
    stageTv.setTextColor(textColor());
    stageTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
    box.addView(stageTv);
    final ProgressBar pb = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
    pb.setMax(100);
    pb.setProgress(5);
    LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(-1, -2);
    pblp.topMargin = AndroidUtilities.dp(12);
    box.addView(pb, pblp);

    AlertDialog.Builder b = new AlertDialog.Builder(act);
    b.setTitle(DrgLang.get("dg_create_clone_btn"));
    b.setView(box);
    final AlertDialog progDlg = b.create();
    progDlg.setCancelable(false);
    progDlg.setCanceledOnTouchOutside(false);
    try { progDlg.show(); } catch (Throwable ignored) {}

    new Thread(() -> {
      try {
        Bitmap iconBmp = pendingIconBmp != null ? pendingIconBmp : loadSavedIcon(act);
        if (iconBmp == null) iconBmp = createFallbackCalcBitmap(256);
        ByteArrayOutputStream ibos = new ByteArrayOutputStream();
        iconBmp.compress(Bitmap.CompressFormat.PNG, 100, ibos);
        byte[] iconPng = ibos.toByteArray();

        DrgApkCloner.CloneConfig cfg = new DrgApkCloner.CloneConfig();
        // If already running inside a clone, keep same packageName & key so it updates cleanly in place!
        if (isCloneApp()) {
          DrgApkCloner.CloneConfig existing = buildCurrentCloneConfig(act);
          cfg.newPackageName = act.getPackageName();
          cfg.keyBundleBytes = existing != null ? existing.keyBundleBytes : DrgApkCloner.generateKeyBundle();
        } else {
          cfg.newPackageName = DrgApkCloner.generateClonePackageName();
          cfg.keyBundleBytes = DrgApkCloner.generateKeyBundle();
        }
        cfg.customName = pendingName;
        cfg.pinHash = sha256Pin(pendingPin);
        cfg.notifAllowed = pendingNotifAllowed;
        cfg.clearCacheOnExit = clearOnExit;
        cfg.iconPng256 = iconPng;

        File inputApk = new File(act.getApplicationInfo().sourceDir);
        File cacheDir = new File(act.getFilesDir(), "cache");
        if (!cacheDir.exists()) cacheDir.mkdirs();
        File outApk = new File(cacheDir, "DrgClone_install_" + System.currentTimeMillis() + ".apk");

        DrgApkCloner.cloneApk(inputApk, outApk, cfg, (pct, st) -> AndroidUtilities.runOnUIThread(() -> {
          try {
            pb.setProgress(pct);
            stageTv.setText(st + " (" + pct + "%)");
          } catch (Throwable ignored) {}
        }));

        // If updating an existing clone config directly, save locally too
        if (isCloneApp()) {
          saveIconBitmap(act, iconBmp);
          writeFileBytes(new File(act.getFilesDir(), KEY_FILE), cfg.keyBundleBytes);
          SharedPreferences s = sp();
          if (s != null) {
            s.edit()
                .putBoolean(K_ENABLED, true)
                .putString(K_NAME, pendingName)
                .putString(K_PIN_HASH, cfg.pinHash)
                .putBoolean(K_NOTIF_ALLOWED, pendingNotifAllowed)
                .putBoolean(K_CLEAR_CACHE_EXIT, clearOnExit)
                .apply();
          }
          if (!pendingNotifAllowed) cancelAllNotificationsNow(act);
        }

        AndroidUtilities.runOnUIThread(() -> {
          cloningInFlight = false;
          try { progDlg.dismiss(); } catch (Throwable ignored) {}
          pendingInstallCloneApk = outApk;
          promptInstallClone(act, outApk);
        });
      } catch (Throwable t) {
        AndroidUtilities.runOnUIThread(() -> {
          cloningInFlight = false;
          try { progDlg.dismiss(); } catch (Throwable ignored) {}
          AlertDialog.Builder eb = new AlertDialog.Builder(act);
          eb.setTitle("Clone Error");
          eb.setMessage(String.valueOf(t.getMessage()));
          eb.setPositiveButton("OK", null);
          try { eb.show(); } catch (Throwable ignored) {}
        });
      }
    }, "DrgCloneBuilder").start();
  }

  private static void promptInstallClone(final Activity act, final File apkFile) {
    AlertDialog.Builder b = new AlertDialog.Builder(act);
    b.setTitle(DrgLang.get("dg_cl_ready_title"));
    b.setMessage(DrgLang.get("dg_cl_ready_msg"));
    b.setPositiveButton(DrgLang.get("dg_cl_install_btn"), (d, w) -> launchInstallerForFile(act, apkFile));
    b.setNegativeButton(DrgPluginManager.tgStr("Close", "Закрити", "Закрыть", "Close"), null);
    b.show();
  }

  public static void launchInstallerForFile(final Activity act, final File apkFile) {
    try {
      if (ApplicationLoader.applicationLoaderInstance != null &&
          !ApplicationLoader.applicationLoaderInstance.checkApkInstallPermissions(act)) {
        return;
      }
      Intent intent = new Intent(Intent.ACTION_VIEW);
      intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
      Uri uri;
      if (Build.VERSION.SDK_INT >= 24) {
        uri = FileProvider.getUriForFile(act, act.getPackageName() + ".provider", apkFile);
      } else {
        uri = Uri.fromFile(apkFile);
      }
      intent.setDataAndType(uri, "application/vnd.android.package-archive");
      act.startActivity(intent);
    } catch (Throwable t) {
      DrgPluginManager.toast("Install error: " + t.getMessage());
    }
  }

  // ==================== FULL-SCREEN WORKING CALCULATOR GATE ====================

  public static void onActivityResume(final LaunchActivity la) {
    if (la == null) return;
    try {
      ensureCloneSeedLoaded(la);
      if (isEnabled() && !isUnlockedState()) {
        showGate(la);
      } else {
        hideGate(la);
        updateRelockPillVisibility(la.findViewById(android.R.id.content));
      }
    } catch (Throwable ignored) {}
  }

  public static void onActivityPause(final LaunchActivity la) {
    if (la == null) return;
    try {
      ensureCloneSeedLoaded(la);
      if (!la.isChangingConfigurations() && !pickingIcon && !cloningInFlight) {
        if (isClearCacheOnExit()) {
          clearAllCacheNow(la);
        }
        // Do NOT auto-relock on exit - user manually taps "Повернути маскування" pill in search bar!
      }
    } catch (Throwable ignored) {}
  }

  public static boolean onBackPressed(final LaunchActivity la) {
    if (la == null) return false;
    if (isEnabled() && !isUnlockedState()) {
      try { la.moveTaskToBack(true); } catch (Throwable ignored) {}
      return true;
    }
    return false;
  }

  private static void hideGate(final LaunchActivity la) {
    try {
      ViewGroup content = la.findViewById(android.R.id.content);
      if (content != null) {
        View old = content.findViewWithTag(OVERLAY_TAG);
        if (old != null) content.removeView(old);
      }
    } catch (Throwable ignored) {}
  }

  private static void showGate(final LaunchActivity la) {
    try {
      ViewGroup content = la.findViewById(android.R.id.content);
      if (content == null) return;
      View existing = content.findViewWithTag(OVERLAY_TAG);
      if (existing != null) {
        existing.bringToFront();
        return;
      }
      View gate = buildCalculatorView(la);
      gate.setTag(OVERLAY_TAG);
      gate.setClickable(true);
      gate.setFocusable(true);
      content.addView(gate, new FrameLayout.LayoutParams(-1, -1));
      gate.bringToFront();
    } catch (Throwable ignored) {}
  }

  private static View buildCalculatorView(final LaunchActivity la) {
    final LinearLayout root = new LinearLayout(la);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(0xFF000000);
    int topPad = Math.max(AndroidUtilities.statusBarHeight, AndroidUtilities.dp(24));
    int botPad = AndroidUtilities.dp(20);
    root.setPadding(AndroidUtilities.dp(14), topPad, AndroidUtilities.dp(14), botPad);

    // Display spacer + history + main display
    View spacer = new View(la);
    root.addView(spacer, new LinearLayout.LayoutParams(-1, 0, 1f));

    final TextView histTv = new TextView(la);
    histTv.setText("");
    histTv.setTextColor(0x88FFFFFF);
    histTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22f);
    histTv.setGravity(Gravity.END);
    histTv.setSingleLine(true);
    histTv.setEllipsize(TextUtils.TruncateAt.START);
    histTv.setPadding(AndroidUtilities.dp(14), 0, AndroidUtilities.dp(14), AndroidUtilities.dp(6));
    root.addView(histTv);

    final TextView dispTv = new TextView(la);
    dispTv.setText("0");
    dispTv.setTextColor(0xFFFFFFFF);
    dispTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 56f);
    dispTv.setGravity(Gravity.END);
    dispTv.setSingleLine(true);
    dispTv.setEllipsize(TextUtils.TruncateAt.START);
    dispTv.setPadding(AndroidUtilities.dp(14), 0, AndroidUtilities.dp(14), AndroidUtilities.dp(18));
    root.addView(dispTv);

    final String[] cur = {""};
    final String[] prev = {""};
    final String[] op = {""};
    final boolean[] justEval = {false};

    final Runnable updateDisplay = () -> {
      String shown = cur[0].isEmpty() ? "0" : cur[0];
      dispTv.setText(shown);
      if (shown.length() > 12) dispTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 32f);
      else if (shown.length() > 8) dispTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 42f);
      else dispTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 56f);
      histTv.setText(op[0].isEmpty() ? "" : (prev[0] + " " + op[0]));
    };

    String[][] rows = new String[][]{
        {"C", "⌫", "%", "÷"},
        {"7", "8", "9", "×"},
        {"4", "5", "6", "−"},
        {"1", "2", "3", "+"},
        {"±", "0", ".", "="}
    };

    for (String[] rKeys : rows) {
      LinearLayout row = new LinearLayout(la);
      row.setOrientation(LinearLayout.HORIZONTAL);
      LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(72));
      rlp.topMargin = AndroidUtilities.dp(10);
      for (final String key : rKeys) {
        TextView btn = new TextView(la);
        btn.setText(key);
        btn.setGravity(Gravity.CENTER);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, "=".equals(key) || "+".equals(key) || "−".equals(key) || "×".equals(key) || "÷".equals(key) ? 28f : 24f);
        boolean isOp = "÷".equals(key) || "×".equals(key) || "−".equals(key) || "+".equals(key) || "=".equals(key);
        boolean isFn = "C".equals(key) || "⌫".equals(key) || "%".equals(key);
        int bgCol = isOp ? 0xFFFF9F0A : (isFn ? 0xFFA5A5A5 : 0xFF2C2C2E);
        int fgCol = isFn ? 0xFF000000 : 0xFFFFFFFF;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidUtilities.dp(36));
        bg.setColor(bgCol);
        btn.setBackground(bg);
        btn.setTextColor(fgCol);
        btn.setOnClickListener(v -> {
          v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
          if ("C".equals(key)) {
            cur[0] = "";
            prev[0] = "";
            op[0] = "";
            justEval[0] = false;
          } else if ("⌫".equals(key)) {
            if (!cur[0].isEmpty()) cur[0] = cur[0].substring(0, cur[0].length() - 1);
          } else if ("±".equals(key)) {
            if (cur[0].startsWith("-")) cur[0] = cur[0].substring(1);
            else if (!cur[0].isEmpty() && !"0".equals(cur[0])) cur[0] = "-" + cur[0];
          } else if ("%".equals(key)) {
            try {
              double val = Double.parseDouble(cur[0].isEmpty() ? "0" : cur[0]);
              cur[0] = formatCalcNum(val / 100.0);
            } catch (Throwable ignored) {}
          } else if (".".equals(key)) {
            if (justEval[0]) { cur[0] = "0"; justEval[0] = false; }
            if (cur[0].isEmpty()) cur[0] = "0.";
            else if (!cur[0].contains(".")) cur[0] += ".";
          } else if ("+".equals(key) || "−".equals(key) || "×".equals(key) || "÷".equals(key)) {
            if (!cur[0].isEmpty()) {
              if (!prev[0].isEmpty() && !op[0].isEmpty()) {
                prev[0] = evalPair(prev[0], cur[0], op[0]);
              } else {
                prev[0] = cur[0];
              }
              cur[0] = "";
            }
            op[0] = key;
            justEval[0] = false;
          } else if ("=".equals(key)) {
            // Secret unlock check BEFORE evaluating!
            if (op[0].isEmpty() && verifyPin(cur[0])) {
              cur[0] = "";
              prev[0] = "";
              op[0] = "";
              setUnlockedState(true);
              hideGate(la);
              updateRelockPillVisibility(la.findViewById(android.R.id.content));
              DrgSecurity.touchDeadMan(UserConfig.selectedAccount);
              DrgPluginManager.onLaunchResume(la);
              return;
            }
            if (!prev[0].isEmpty() && !op[0].isEmpty() && !cur[0].isEmpty()) {
              cur[0] = evalPair(prev[0], cur[0], op[0]);
              prev[0] = "";
              op[0] = "";
              justEval[0] = true;
            }
          } else {
            if (justEval[0]) { cur[0] = ""; justEval[0] = false; }
            if (cur[0].length() < 18) {
              if ("0".equals(cur[0])) cur[0] = key;
              else cur[0] += key;
            }
          }
          updateDisplay.run();
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, -1, 1f);
        blp.leftMargin = AndroidUtilities.dp(5);
        blp.rightMargin = AndroidUtilities.dp(5);
        row.addView(btn, blp);
      }
      root.addView(row, rlp);
    }

    return root;
  }

  private static String evalPair(String aStr, String bStr, String op) {
    try {
      double a = Double.parseDouble(aStr);
      double b = Double.parseDouble(bStr);
      double r;
      if ("+".equals(op)) r = a + b;
      else if ("−".equals(op)) r = a - b;
      else if ("×".equals(op)) r = a * b;
      else if ("÷".equals(op)) {
        if (b == 0.0) return "0";
        r = a / b;
      } else {
        return bStr;
      }
      return formatCalcNum(r);
    } catch (Throwable ignored) {
      return "0";
    }
  }

  private static String formatCalcNum(double v) {
    if (Double.isNaN(v) || Double.isInfinite(v)) return "0";
    if (Math.abs(v) < 1e12 && v == Math.rint(v)) {
      return String.valueOf((long) v);
    }
    String s = String.format(Locale.US, "%.8f", v);
    while (s.contains(".") && (s.endsWith("0") || s.endsWith("."))) {
      s = s.substring(0, s.length() - 1);
    }
    return s;
  }
}
