package org.telegram.messenger;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.ui.LaunchActivity;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Native in-app GitHub Releases updater for DrgGram.
 * - Scans GitHub Releases immediately on cold launch AND automatically every 5 minutes in the background.
 * - Picks any non-draft release whose title, tag, or APK asset contains "ProReady" and differs from the
 *   already-installed build/release, so the button disappears automatically right after updating.
 */
public class DrgUpdate {
  // Stamped automatically by patch.py from GitHub Actions RUN_NO
  public static final int CURRENT_BUILD_NO = 288;

  private static final String RELEASES_API =
      "https://api.github.com/repos/andriyzhygalyuk-blip/DrgGram/releases?per_page=30";
  private static final String PREF_NAME = "drg_global";
  private static final String KEY_PENDING_REL = "drg_upd_pending_rel";
  private static final String KEY_PENDING_TIME = "drg_upd_pending_time";
  private static final String KEY_INSTALLED_REL = "drg_upd_installed_rel";

  private static final long PERIODIC_INTERVAL_MS = 300_000L; // 5 minutes
  private static final long RESUME_COOLDOWN_MS = 60_000L;    // 1 minute on resume

  private static final Pattern TAG_DOT_NUM = Pattern.compile("\\.(\\d+)$");
  private static final Pattern BUILD_NUM_PAT = Pattern.compile("(?i)\\bbuild\\s*#?\\s*(\\d+)\\b");

  private static final AtomicBoolean checking = new AtomicBoolean(false);
  private static final AtomicBoolean downloading = new AtomicBoolean(false);
  private static final AtomicBoolean cancelRequested = new AtomicBoolean(false);
  private static final AtomicBoolean periodicStarted = new AtomicBoolean(false);

  private static volatile long lastSuccessCheckMs = 0L;
  private static volatile long targetRelId = 0L;
  private static volatile String targetTitle = "";
  private static volatile String targetApkUrl = "";
  private static volatile long targetApkSize = 0L;
  private static volatile float downloadProgress = 0f;

  private static final Runnable periodicRunner = new Runnable() {
    @Override
    public void run() {
      try {
        checkNow(LaunchActivity.instance, true);
      } catch (Throwable ignored) {}
      DrgPluginManager.H.postDelayed(this, PERIODIC_INTERVAL_MS);
    }
  };

  private static SharedPreferences prefs() {
    Context ctx = ApplicationLoader.applicationContext;
    return (ctx != null) ? ctx.getSharedPreferences(PREF_NAME, 0) : null;
  }

  private static long getAppLastUpdateTime() {
    try {
      Context ctx = ApplicationLoader.applicationContext;
      if (ctx != null) {
        PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
        return pi.lastUpdateTime;
      }
    } catch (Throwable ignored) {}
    return 0L;
  }

  private static void reconcileInstalledRelease() {
    try {
      SharedPreferences sp = prefs();
      if (sp == null) return;
      long pendingRel = sp.getLong(KEY_PENDING_REL, 0L);
      long pendingTime = sp.getLong(KEY_PENDING_TIME, 0L);
      if (pendingRel > 0L && pendingTime > 0L) {
        long curTime = getAppLastUpdateTime();
        if (curTime > pendingTime) {
          sp.edit()
              .putLong(KEY_INSTALLED_REL, pendingRel)
              .remove(KEY_PENDING_REL)
              .remove(KEY_PENDING_TIME)
              .apply();
        }
      }
    } catch (Throwable ignored) {}
  }

  public static int getCurrentBuildNo() {
    if (CURRENT_BUILD_NO > 1) return CURRENT_BUILD_NO;
    try {
      Context ctx = ApplicationLoader.applicationContext;
      if (ctx != null) {
        PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
        long vc = (Build.VERSION.SDK_INT >= 28) ? pi.getLongVersionCode() : pi.versionCode;
        if (vc > 950000L && vc < 1950000L) return (int) (vc - 950000L);
      }
    } catch (Throwable ignored) {}
    return CURRENT_BUILD_NO;
  }

  public static boolean hasUpdate() {
    return targetRelId > 0L && targetApkUrl != null && !targetApkUrl.isEmpty();
  }

  public static boolean isDownloading() {
    return downloading.get();
  }

  public static float getProgress() {
    return downloadProgress;
  }

  public static long getApkSize() {
    return targetApkSize;
  }

  public static String getTargetTitle() {
    return targetTitle;
  }

  private static File getUpdateCacheDir() {
    Context ctx = ApplicationLoader.applicationContext;
    if (ctx == null) return null;
    File dir = new File(ctx.getFilesDir(), "cache");
    if (!dir.exists()) dir.mkdirs();
    return dir;
  }

  private static File getTargetApkFile(long relId) {
    File dir = getUpdateCacheDir();
    if (dir == null || relId <= 0L) return null;
    return new File(dir, "DrgGram_update_" + relId + ".apk");
  }

  private static boolean isValidApkFile(File f, long expectedSize) {
    if (f == null || !f.exists() || !f.isFile()) return false;
    long len = f.length();
    if (len < 2_000_000L) return false;
    if (expectedSize > 1_000_000L && Math.abs(len - expectedSize) > 65536L) return false;
    try (FileInputStream fis = new FileInputStream(f)) {
      byte[] hdr = new byte[4];
      if (fis.read(hdr) != 4) return false;
      return hdr[0] == 'P' && hdr[1] == 'K' && hdr[2] == 3 && hdr[3] == 4;
    } catch (Throwable ignored) {
      return false;
    }
  }

  public static boolean isReadyToInstall() {
    if (!hasUpdate() || downloading.get()) return false;
    return isValidApkFile(getTargetApkFile(targetRelId), targetApkSize);
  }

  private static void cleanupOldApks(long keepRelId) {
    try {
      File dir = getUpdateCacheDir();
      if (dir == null) return;
      File[] files = dir.listFiles();
      if (files == null) return;
      String keepName = (keepRelId > 0L) ? ("DrgGram_update_" + keepRelId + ".apk") : "";
      String keepClone = (keepRelId > 0L) ? ("DrgClone_update_" + keepRelId + ".apk") : "";
      for (File f : files) {
        String n = f.getName();
        if ((n.startsWith("DrgGram_update_") && !n.equals(keepName)) || (n.startsWith("DrgClone_update_") && !n.equals(keepClone))) {
          if (!downloading.get() || !n.endsWith(".part")) {
            try { f.delete(); } catch (Throwable ignored) {}
          }
        }
      }
    } catch (Throwable ignored) {}
  }

  private static int extractBuildNo(String tag, String name) {
    if (tag != null) {
      Matcher m = TAG_DOT_NUM.matcher(tag.trim());
      if (m.find()) {
        try { return Integer.parseInt(m.group(1)); } catch (Throwable ignored) {}
      }
    }
    if (name != null) {
      Matcher m = BUILD_NUM_PAT.matcher(name);
      if (m.find()) {
        try { return Integer.parseInt(m.group(1)); } catch (Throwable ignored) {}
      }
    }
    if (tag != null) {
      Matcher m = BUILD_NUM_PAT.matcher(tag);
      if (m.find()) {
        try { return Integer.parseInt(m.group(1)); } catch (Throwable ignored) {}
      }
    }
    return 0;
  }

  private static boolean hasProReadyWord(String s) {
    return s != null && s.toLowerCase(Locale.US).contains("proready");
  }

  private static boolean isAlreadyInstalledRelease(long rid, int relBuildNo) {
    int curBuild = getCurrentBuildNo();
    if (relBuildNo > 0 && curBuild > 0 && relBuildNo == curBuild) {
      return true;
    }
    SharedPreferences sp = prefs();
    if (sp != null && rid > 0L && sp.getLong(KEY_INSTALLED_REL, 0L) == rid) {
      return true;
    }
    return false;
  }

  private static void notifyUiUpdateAvailable() {
    Runnable r = () -> {
      try {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.appUpdateAvailable);
      } catch (Throwable ignored) {}
    };
    AndroidUtilities.runOnUIThread(r);
    AndroidUtilities.runOnUIThread(r, 900L);
  }

  private static void notifyUiProgress() {
    AndroidUtilities.runOnUIThread(() -> {
      try {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.appUpdateLoading);
      } catch (Throwable ignored) {}
    });
  }

  public static void startPeriodicScanner() {
    if (periodicStarted.compareAndSet(false, true)) {
      DrgPluginManager.H.removeCallbacks(periodicRunner);
      DrgPluginManager.H.postDelayed(periodicRunner, PERIODIC_INTERVAL_MS);
    }
  }

  public static void checkOnLaunch(final Activity activity, final boolean force) {
    startPeriodicScanner();
    reconcileInstalledRelease();
    boolean coldStart = (lastSuccessCheckMs == 0L);
    long now = SystemClock.uptimeMillis();
    if (!force && !coldStart && (now - lastSuccessCheckMs) < RESUME_COOLDOWN_MS) {
      if (hasUpdate()) notifyUiUpdateAvailable();
      return;
    }
    checkNow(activity, force || coldStart);
  }

  private static void checkNow(final Activity activity, final boolean force) {
    if (!checking.compareAndSet(false, true)) return;

    new Thread(() -> {
      HttpURLConnection con = null;
      try {
        reconcileInstalledRelease();
        con = (HttpURLConnection) new URL(RELEASES_API).openConnection();
        con.setConnectTimeout(9000);
        con.setReadTimeout(10000);
        con.setInstanceFollowRedirects(true);
        con.setRequestProperty("User-Agent", "DrgGram-Updater/" + getCurrentBuildNo());
        con.setRequestProperty("Accept", "application/vnd.github+json");

        int code = con.getResponseCode();
        if (code != 200) return;

        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(con.getInputStream(), "UTF-8"))) {
          String line;
          while ((line = br.readLine()) != null) sb.append(line);
        }

        JSONArray arr = new JSONArray(sb.toString());
        long chosenRelId = 0L;
        String chosenTitle = "";
        String chosenUrl = "";
        long chosenSize = 0L;

        // GitHub returns newest releases first; pick the newest non-draft release marked with ProReady
        for (int i = 0; i < arr.length(); i++) {
          JSONObject rel = arr.optJSONObject(i);
          if (rel == null || rel.optBoolean("draft", false)) continue;
          long rid = rel.optLong("id", 0L);
          String tag = rel.optString("tag_name", "");
          String name = rel.optString("name", "");
          boolean relMatched = hasProReadyWord(name) || hasProReadyWord(tag);

          JSONArray assets = rel.optJSONArray("assets");
          if (assets == null) continue;

          String apkUrl = "";
          long apkSize = 0L;
          for (int j = 0; j < assets.length(); j++) {
            JSONObject a = assets.optJSONObject(j);
            if (a == null) continue;
            String aname = a.optString("name", "");
            String dl = a.optString("browser_download_url", "");
            long sz = a.optLong("size", 0L);
            if (dl.isEmpty() || sz < 1_000_000L) continue;
            if (!aname.toLowerCase(Locale.US).endsWith(".apk")) continue;
            boolean assetMatched = hasProReadyWord(aname);
            if (!relMatched && !assetMatched) continue;
            apkUrl = dl;
            apkSize = sz;
            if (assetMatched || "DrgGram.apk".equalsIgnoreCase(aname)) break;
          }

          if (!apkUrl.isEmpty() && rid > 0L) {
            int relBuildNo = extractBuildNo(tag, name);
            if (isAlreadyInstalledRelease(rid, relBuildNo)) {
              // User is already running this ProReady build -> no update needed
              chosenRelId = 0L;
              break;
            }
            chosenRelId = rid;
            chosenTitle = name.isEmpty() ? tag : name;
            chosenUrl = apkUrl;
            chosenSize = apkSize;
            break;
          }
        }

        lastSuccessCheckMs = SystemClock.uptimeMillis();
        if (chosenRelId > 0L) {
          boolean changed = (chosenRelId != targetRelId) || !chosenUrl.equals(targetApkUrl);
          if (changed && downloading.get()) {
            cancelRequested.set(true);
          }
          targetRelId = chosenRelId;
          targetTitle = chosenTitle;
          targetApkUrl = chosenUrl;
          targetApkSize = chosenSize;
          cleanupOldApks(chosenRelId);
          notifyUiUpdateAvailable();
        } else {
          if (targetRelId != 0L) {
            targetRelId = 0L;
            targetTitle = "";
            targetApkUrl = "";
            targetApkSize = 0L;
            notifyUiUpdateAvailable();
          }
          cleanupOldApks(0L);
        }
      } catch (Throwable ignored) {
      } finally {
        if (con != null) {
          try { con.disconnect(); } catch (Throwable ignored) {}
        }
        checking.set(false);
      }
    }, "DrgUpdateCheck").start();
  }

  public static void startDownload(final Activity activity) {
    if (!hasUpdate()) return;
    if (isReadyToInstall()) {
      installDownloadedApk(activity);
      return;
    }
    if (!downloading.compareAndSet(false, true)) return;
    cancelRequested.set(false);
    downloadProgress = 0f;
    notifyUiProgress();

    final long relId = targetRelId;
    final String urlStr = targetApkUrl;
    final long expectedSize = targetApkSize;

    new Thread(() -> {
      HttpURLConnection con = null;
      File finalApk = getTargetApkFile(relId);
      File partFile = (finalApk != null) ? new File(finalApk.getParentFile(), finalApk.getName() + ".part") : null;
      boolean ok = false;
      try {
        if (finalApk == null || partFile == null) return;
        if (partFile.exists()) partFile.delete();

        String curUrl = urlStr;
        for (int hop = 0; hop < 6; hop++) {
          if (con != null) {
            try { con.disconnect(); } catch (Throwable ignored) {}
          }
          con = (HttpURLConnection) new URL(curUrl).openConnection();
          con.setConnectTimeout(15000);
          con.setReadTimeout(25000);
          con.setInstanceFollowRedirects(false);
          con.setRequestProperty("User-Agent", "DrgGram-Updater/" + getCurrentBuildNo());
          int code = con.getResponseCode();
          if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
            String loc = con.getHeaderField("Location");
            if (loc == null || loc.isEmpty()) break;
            curUrl = loc;
            continue;
          }
          break;
        }
        if (con == null || con.getResponseCode() != 200) return;

        long contentLen = (Build.VERSION.SDK_INT >= 24) ? con.getContentLengthLong() : con.getContentLength();
        long total = (contentLen > 0) ? contentLen : expectedSize;
        long downloaded = 0L;
        long lastNotifyMs = 0L;

        try (InputStream is = new BufferedInputStream(con.getInputStream(), 32768);
             FileOutputStream fos = new FileOutputStream(partFile)) {
          byte[] buf = new byte[32768];
          int r;
          while ((r = is.read(buf)) != -1) {
            if (cancelRequested.get()) return;
            fos.write(buf, 0, r);
            downloaded += r;
            if (total > 0) {
              downloadProgress = Math.max(0f, Math.min(0.99f, (float) downloaded / (float) total));
            }
            long now = SystemClock.uptimeMillis();
            if (now - lastNotifyMs >= 110L) {
              lastNotifyMs = now;
              notifyUiProgress();
            }
          }
          fos.flush();
        }

        if (cancelRequested.get()) return;
        if (!isValidApkFile(partFile, expectedSize)) return;
        if (finalApk.exists()) finalApk.delete();
        if (!partFile.renameTo(finalApk)) return;

        downloadProgress = 1f;
        ok = true;
      } catch (Throwable ignored) {
      } finally {
        if (con != null) {
          try { con.disconnect(); } catch (Throwable ignored) {}
        }
        if (!ok && partFile != null && partFile.exists()) {
          try { partFile.delete(); } catch (Throwable ignored) {}
        }
        downloading.set(false);
        boolean wasCancelled = cancelRequested.getAndSet(false);
        notifyUiProgress();
        notifyUiUpdateAvailable();
        if (ok && !wasCancelled) {
          AndroidUtilities.runOnUIThread(() -> {
            Activity act = (activity != null && !activity.isFinishing()) ? activity : LaunchActivity.instance;
            if (act != null && !act.isFinishing()) {
              installDownloadedApk(act);
            }
          });
        }
      }
    }, "DrgUpdateDownload").start();
  }

  public static void cancelDownload() {
    if (downloading.get()) {
      cancelRequested.set(true);
    }
  }

  private static File getTargetCloneApkFile(long relId) {
    File dir = getUpdateCacheDir();
    if (dir == null || relId <= 0L) return null;
    return new File(dir, "DrgClone_update_" + relId + ".apk");
  }

  public static void installDownloadedApk(final Activity activity) {
    try {
      final Activity act = (activity != null && !activity.isFinishing()) ? activity : LaunchActivity.instance;
      if (act == null || act.isFinishing()) return;
      final File apk = getTargetApkFile(targetRelId);
      if (!isValidApkFile(apk, targetApkSize)) {
        if (apk != null && apk.exists()) apk.delete();
        notifyUiUpdateAvailable();
        startDownload(act);
        return;
      }
      if (ApplicationLoader.applicationLoaderInstance != null &&
          !ApplicationLoader.applicationLoaderInstance.checkApkInstallPermissions(act)) {
        return;
      }
      // If running inside a disguised clone, automatically repack & re-sign with the clone's own key/name/icon/package!
      if (DrgDisguise.isCloneApp()) {
        final File cloneApk = getTargetCloneApkFile(targetRelId);
        if (cloneApk != null && isValidApkFile(cloneApk, 0L)) {
          launchApkInstaller(act, cloneApk);
          return;
        }
        if (cloneApk == null) return;
        DrgPluginManager.toast(DrgLang.get("dg_upd_repack"));
        new Thread(() -> {
          try {
            DrgApkCloner.repackForUpdate(act, apk, cloneApk, null);
            AndroidUtilities.runOnUIThread(() -> launchApkInstaller(act, cloneApk));
          } catch (Throwable t) {
            AndroidUtilities.runOnUIThread(() -> {
              try {
                Toast.makeText(act, "Update repack error: " + t.getMessage(), Toast.LENGTH_LONG).show();
              } catch (Throwable ignored) {}
            });
          }
        }, "DrgUpdateRepack").start();
        return;
      }
      launchApkInstaller(act, apk);
    } catch (Throwable t) {
      try {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null) Toast.makeText(ctx, "Install error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
      } catch (Throwable ignored) {}
    }
  }

  private static void launchApkInstaller(final Activity act, final File apk) {
    try {
      SharedPreferences sp = prefs();
      if (sp != null && targetRelId > 0L) {
        sp.edit()
            .putLong(KEY_PENDING_REL, targetRelId)
            .putLong(KEY_PENDING_TIME, getAppLastUpdateTime())
            .commit();
      }
      Intent intent = new Intent(Intent.ACTION_VIEW);
      intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
      Uri uri;
      if (Build.VERSION.SDK_INT >= 24) {
        uri = FileProvider.getUriForFile(act, act.getPackageName() + ".provider", apk);
      } else {
        uri = Uri.fromFile(apk);
      }
      intent.setDataAndType(uri, "application/vnd.android.package-archive");
      act.startActivity(intent);
    } catch (Throwable t) {
      try {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null) Toast.makeText(ctx, "Install error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
      } catch (Throwable ignored) {}
    }
  }
}
