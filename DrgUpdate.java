package org.telegram.messenger;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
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
 * Scans andriyzhygalyuk-blip/DrgGram releases for the highest build number strictly greater
 * than the installed build whose title or tag contains "ProReady", then drives Telegram's
 * native UpdateLayout bottom bar to download and install the APK directly from GitHub.
 */
public class DrgUpdate {
  // Stamped automatically by patch.py from GitHub Actions RUN_NO
  public static final int CURRENT_BUILD_NO = 285;

  private static final String RELEASES_API =
      "https://api.github.com/repos/andriyzhygalyuk-blip/DrgGram/releases?per_page=30";
  private static final long CHECK_COOLDOWN_MS = 180_000L;
  private static final Pattern TAG_DOT_NUM = Pattern.compile("\\.(\\d+)$");
  private static final Pattern BUILD_NUM_PAT = Pattern.compile("(?i)\\bbuild\\s*#?\\s*(\\d+)\\b");
  private static final Pattern TRAIL_NUM_PAT = Pattern.compile("(\\d+)$");

  private static final AtomicBoolean checking = new AtomicBoolean(false);
  private static final AtomicBoolean downloading = new AtomicBoolean(false);
  private static final AtomicBoolean cancelRequested = new AtomicBoolean(false);

  private static volatile long lastSuccessCheckMs = 0L;
  private static volatile int targetBuildNo = 0;
  private static volatile String targetTitle = "";
  private static volatile String targetApkUrl = "";
  private static volatile long targetApkSize = 0L;
  private static volatile float downloadProgress = 0f;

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
    return targetBuildNo > getCurrentBuildNo() && targetApkUrl != null && !targetApkUrl.isEmpty();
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

  public static int getTargetBuildNo() {
    return targetBuildNo;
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

  private static File getTargetApkFile(int buildNo) {
    File dir = getUpdateCacheDir();
    if (dir == null || buildNo <= 0) return null;
    return new File(dir, "DrgGram_update_" + buildNo + ".apk");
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
    return isValidApkFile(getTargetApkFile(targetBuildNo), targetApkSize);
  }

  private static void cleanupOldApks(int keepBuildNo) {
    try {
      File dir = getUpdateCacheDir();
      if (dir == null) return;
      File[] files = dir.listFiles();
      if (files == null) return;
      String keepName = (keepBuildNo > 0) ? ("DrgGram_update_" + keepBuildNo + ".apk") : "";
      for (File f : files) {
        String n = f.getName();
        if (n.startsWith("DrgGram_update_") && !n.equals(keepName)) {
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
      Matcher m2 = TRAIL_NUM_PAT.matcher(tag.trim());
      if (m2.find()) {
        try { return Integer.parseInt(m2.group(1)); } catch (Throwable ignored) {}
      }
    }
    return 0;
  }

  private static boolean isProReadyRelease(String tag, String name) {
    if (name != null && name.toLowerCase(Locale.US).contains("proready")) return true;
    if (tag != null && tag.toLowerCase(Locale.US).contains("proready")) return true;
    return false;
  }

  private static void notifyUiUpdateAvailable() {
    AndroidUtilities.runOnUIThread(() -> {
      try {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.appUpdateAvailable);
      } catch (Throwable ignored) {}
    });
  }

  private static void notifyUiProgress() {
    AndroidUtilities.runOnUIThread(() -> {
      try {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.appUpdateLoading);
      } catch (Throwable ignored) {}
    });
  }

  public static void checkOnLaunch(final Activity activity, final boolean force) {
    long now = SystemClock.uptimeMillis();
    if (!force && lastSuccessCheckMs > 0 && (now - lastSuccessCheckMs) < CHECK_COOLDOWN_MS) {
      if (hasUpdate()) notifyUiUpdateAvailable();
      return;
    }
    if (!checking.compareAndSet(false, true)) return;

    new Thread(() -> {
      HttpURLConnection con = null;
      try {
        final int curBuild = getCurrentBuildNo();
        cleanupOldApks(targetBuildNo > curBuild ? targetBuildNo : 0);

        con = (HttpURLConnection) new URL(RELEASES_API).openConnection();
        con.setConnectTimeout(9000);
        con.setReadTimeout(10000);
        con.setInstanceFollowRedirects(true);
        con.setRequestProperty("User-Agent", "DrgGram-Updater/" + curBuild);
        con.setRequestProperty("Accept", "application/vnd.github+json");

        int code = con.getResponseCode();
        if (code != 200) return;

        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(con.getInputStream(), "UTF-8"))) {
          String line;
          while ((line = br.readLine()) != null) sb.append(line);
        }

        JSONArray arr = new JSONArray(sb.toString());
        int bestBuild = 0;
        String bestTitle = "";
        String bestUrl = "";
        long bestSize = 0L;

        for (int i = 0; i < arr.length(); i++) {
          JSONObject rel = arr.optJSONObject(i);
          if (rel == null || rel.optBoolean("draft", false)) continue;
          String tag = rel.optString("tag_name", "");
          String name = rel.optString("name", "");
          if (!isProReadyRelease(tag, name)) continue;

          int bno = extractBuildNo(tag, name);
          if (bno <= curBuild || bno <= bestBuild) continue;

          JSONArray assets = rel.optJSONArray("assets");
          if (assets == null) continue;
          String chosenUrl = "";
          long chosenSize = 0L;
          for (int j = 0; j < assets.length(); j++) {
            JSONObject a = assets.optJSONObject(j);
            if (a == null) continue;
            String aname = a.optString("name", "");
            String dl = a.optString("browser_download_url", "");
            long sz = a.optLong("size", 0L);
            if (dl.isEmpty() || sz < 1_000_000L) continue;
            if (!aname.toLowerCase(Locale.US).endsWith(".apk")) continue;
            chosenUrl = dl;
            chosenSize = sz;
            if ("DrgGram.apk".equalsIgnoreCase(aname)) break;
          }
          if (!chosenUrl.isEmpty()) {
            bestBuild = bno;
            bestTitle = name.isEmpty() ? tag : name;
            bestUrl = chosenUrl;
            bestSize = chosenSize;
          }
        }

        lastSuccessCheckMs = SystemClock.uptimeMillis();
        if (bestBuild > curBuild) {
          boolean changed = (bestBuild != targetBuildNo) || !bestUrl.equals(targetApkUrl);
          if (changed && downloading.get()) {
            cancelRequested.set(true);
          }
          targetBuildNo = bestBuild;
          targetTitle = bestTitle;
          targetApkUrl = bestUrl;
          targetApkSize = bestSize;
          cleanupOldApks(bestBuild);
          notifyUiUpdateAvailable();
        } else {
          if (targetBuildNo != 0) {
            targetBuildNo = 0;
            targetTitle = "";
            targetApkUrl = "";
            targetApkSize = 0L;
            notifyUiUpdateAvailable();
          }
          cleanupOldApks(0);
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

    final int buildNo = targetBuildNo;
    final String urlStr = targetApkUrl;
    final long expectedSize = targetApkSize;

    new Thread(() -> {
      HttpURLConnection con = null;
      File finalApk = getTargetApkFile(buildNo);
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

  public static void installDownloadedApk(final Activity activity) {
    try {
      Activity act = (activity != null && !activity.isFinishing()) ? activity : LaunchActivity.instance;
      if (act == null || act.isFinishing()) return;
      File apk = getTargetApkFile(targetBuildNo);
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
      Intent intent = new Intent(Intent.ACTION_VIEW);
      intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
      Uri uri;
      if (Build.VERSION.SDK_INT >= 24) {
        uri = FileProvider.getUriForFile(act, ApplicationLoader.getApplicationId() + ".provider", apk);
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
