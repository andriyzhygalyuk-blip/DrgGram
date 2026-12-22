package org.telegram.messenger;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.StatFs;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class DrgAiEngine {
  public interface TokenCallback {
    void onToken(String piece);
  }

  public interface DownloadListener {
    void onProgress(int percent, long downloadedBytes, long totalBytes, double mbPerSec);
    void onDone(File modelFile);
    void onError(String message);
    void onCancelled();
  }

  // Primary imatrix-quantized Qwen3-4B-Instruct-2507 Q4_K_M (~2.33 GiB, HTTP 200, non-gated)
  public static final String MODEL_URL_PRIMARY =
      "https://huggingface.co/bartowski/Qwen_Qwen3-4B-Instruct-2507-GGUF/resolve/main/Qwen_Qwen3-4B-Instruct-2507-Q4_K_M.gguf";
  public static final String MODEL_URL_FALLBACK =
      "https://huggingface.co/unsloth/Qwen3-4B-Instruct-2507-GGUF/resolve/main/Qwen3-4B-Instruct-2507-Q4_K_M.gguf";
  public static final String MODEL_FILE_NAME = "qwen3-4b-instruct-2507-q4_k_m.gguf";
  public static final long EXPECTED_MIN_BYTES = 2_400_000_000L;
  public static final long EXPECTED_BYTES_HINT = 2_497_280_736L;

  private static final int GGML_TYPE_Q8_0 = 8;

  private static volatile boolean nativeLibChecked = false;
  private static volatile boolean nativeLibLoaded = false;
  private static volatile long modelHandle = 0L;
  private static volatile boolean isDownloading = false;
  private static final AtomicBoolean cancelDownload = new AtomicBoolean(false);
  private static final ExecutorService exec = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "DrgAiWorker");
    t.setPriority(Thread.NORM_PRIORITY);
    return t;
  });

  private static native long nativeLoad(String modelPath, int nCtx, int nBatch, int nThreads, int kvType);
  private static native String nativeGenerate(long handle, String prompt, String grammar, int maxTokens, float temp, TokenCallback cb);
  private static native void nativeAbort();
  private static native void nativeFree(long handle);
  private static native String nativeLastError();

  public static boolean isNativeAvailable() {
    if (!nativeLibChecked) {
      nativeLibChecked = true;
      try {
        System.loadLibrary("drg_llama");
        nativeLibLoaded = true;
      } catch (Throwable t) {
        nativeLibLoaded = false;
      }
    }
    return nativeLibLoaded;
  }

  public static File getModelDir(Context ctx) {
    Context c = ctx != null ? ctx : ApplicationLoader.applicationContext;
    File dir = new File(c.getFilesDir(), "drg_ai");
    if (!dir.exists()) dir.mkdirs();
    return dir;
  }

  public static File getModelFile(Context ctx) {
    return new File(getModelDir(ctx), MODEL_FILE_NAME);
  }

  public static File getPartFile(Context ctx) {
    return new File(getModelDir(ctx), MODEL_FILE_NAME + ".part");
  }

  public static boolean isModelDownloaded(Context ctx) {
    File f = getModelFile(ctx);
    return f.exists() && f.length() >= EXPECTED_MIN_BYTES;
  }

  public static boolean isDownloading() {
    return isDownloading;
  }

  public static void cancelDownload() {
    cancelDownload.set(true);
  }

  public static void deleteModel(Context ctx) {
    abortGeneration();
    unloadModel();
    try { getModelFile(ctx).delete(); } catch (Throwable ignored) {}
    try { getPartFile(ctx).delete(); } catch (Throwable ignored) {}
  }

  public static String getDeviceProfileSummary(Context ctx) {
    try {
      Context c = ctx != null ? ctx : ApplicationLoader.applicationContext;
      ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
      ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
      am.getMemoryInfo(mi);
      double totalGb = mi.totalMem / (1024.0 * 1024.0 * 1024.0);
      double availGb = mi.availMem / (1024.0 * 1024.0 * 1024.0);
      int[] cfg = computeAdaptiveParams(c);
      return String.format(java.util.Locale.US, "RAM: %.1f/%.1f GB | ctx=%d, thr=%d, mmap", availGb, totalGb, cfg[0], cfg[2]);
    } catch (Throwable t) {
      return "mmap adaptive";
    }
  }

  /** Returns [nCtx, nBatch, nThreads, kvType] tuned to available device RAM & CPU cores. */
  public static int[] computeAdaptiveParams(Context ctx) {
    int cores = Math.max(2, Runtime.getRuntime().availableProcessors());
    long totalBytes = 6L * 1024L * 1024L * 1024L;
    long availBytes = 2L * 1024L * 1024L * 1024L;
    try {
      Context c = ctx != null ? ctx : ApplicationLoader.applicationContext;
      ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
      ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
      am.getMemoryInfo(mi);
      totalBytes = mi.totalMem;
      availBytes = mi.availMem;
    } catch (Throwable ignored) {}
    double totalGb = totalBytes / (1024.0 * 1024.0 * 1024.0);
    double availGb = availBytes / (1024.0 * 1024.0 * 1024.0);
    int nCtx, nBatch, nThreads;
    if (totalGb <= 4.6 || availGb <= 1.6) {
      nCtx = 1024;
      nBatch = 256;
      nThreads = Math.max(2, Math.min(4, cores - 1));
    } else if (totalGb <= 7.6 || availGb <= 3.0) {
      nCtx = 1536;
      nBatch = 256;
      nThreads = Math.max(3, Math.min(4, cores - 1));
    } else {
      nCtx = 2048;
      nBatch = 512;
      nThreads = Math.max(4, Math.min(6, cores - 2));
    }
    return new int[]{nCtx, nBatch, nThreads, GGML_TYPE_Q8_0};
  }

  public static String getLastError() {
    if (!nativeLibLoaded) return "";
    try { return nativeLastError(); } catch (Throwable ignored) { return ""; }
  }

  public static void startDownload(final Context ctx, final DownloadListener listener) {
    if (isDownloading) return;
    if (isModelDownloaded(ctx)) {
      if (listener != null) AndroidUtilities.runOnUIThread(() -> listener.onDone(getModelFile(ctx)));
      return;
    }
    try {
      StatFs st = new StatFs(getModelDir(ctx).getAbsolutePath());
      long free = Build.VERSION.SDK_INT >= 18 ? st.getAvailableBytes() : (long) st.getAvailableBlocks() * st.getBlockSize();
      long need = EXPECTED_BYTES_HINT - getPartFile(ctx).length() + (120L * 1024L * 1024L);
      if (free < need) {
        if (listener != null) AndroidUtilities.runOnUIThread(() -> listener.onError(DrgLang.get("ai_err_space")));
        return;
      }
    } catch (Throwable ignored) {}

    isDownloading = true;
    cancelDownload.set(false);
    new Thread(() -> {
      String[] urls = {MODEL_URL_PRIMARY, MODEL_URL_FALLBACK};
      String lastErr = "Download failed";
      for (String rawUrl : urls) {
        if (cancelDownload.get()) break;
        try {
          boolean ok = downloadSingle(ctx, rawUrl, listener);
          if (ok) {
            isDownloading = false;
            return;
          }
          if (cancelDownload.get()) {
            isDownloading = false;
            if (listener != null) AndroidUtilities.runOnUIThread(listener::onCancelled);
            return;
          }
        } catch (Throwable t) {
          lastErr = t.getMessage() != null ? t.getMessage() : "Network error";
        }
      }
      isDownloading = false;
      if (cancelDownload.get()) {
        if (listener != null) AndroidUtilities.runOnUIThread(listener::onCancelled);
      } else {
        final String errFinal = lastErr;
        if (listener != null) AndroidUtilities.runOnUIThread(() -> listener.onError(errFinal));
      }
    }, "DrgAiDownload").start();
  }

  private static boolean downloadSingle(Context ctx, String startUrl, DownloadListener listener) throws Exception {
    File part = getPartFile(ctx);
    File dst = getModelFile(ctx);
    long existing = part.exists() ? part.length() : 0L;

    HttpURLConnection con = openFollowRedirects(startUrl, existing);
    int code = con.getResponseCode();
    if (code == 416 && existing >= EXPECTED_MIN_BYTES) {
      part.renameTo(dst);
      if (listener != null) AndroidUtilities.runOnUIThread(() -> listener.onDone(dst));
      return true;
    }
    if (code != 200 && code != 206) {
      throw new Exception("HTTP " + code);
    }
    boolean append = (code == 206 && existing > 0L);
    if (!append) existing = 0L;

    long total = EXPECTED_BYTES_HINT;
    long cl = Build.VERSION.SDK_INT >= 24 ? con.getContentLengthLong() : con.getContentLength();
    if (cl > 0) total = existing + cl;

    long downloaded = existing;
    long startMs = System.currentTimeMillis();
    long lastUiMs = 0L;
    byte[] buf = new byte[128 * 1024];

    try (InputStream is = con.getInputStream(); FileOutputStream fos = new FileOutputStream(part, append)) {
      int r;
      while ((r = is.read(buf)) != -1) {
        if (cancelDownload.get()) {
          fos.flush();
          return false;
        }
        fos.write(buf, 0, r);
        downloaded += r;
        long now = System.currentTimeMillis();
        if (listener != null && (now - lastUiMs >= 180L || downloaded >= total)) {
          lastUiMs = now;
          final long cur = downloaded;
          final long tot = Math.max(total, cur);
          final int pct = (int) Math.max(0, Math.min(100, (cur * 100L) / tot));
          double elapsedSec = Math.max(0.2, (now - startMs) / 1000.0);
          final double mbps = ((cur - existing) / (1024.0 * 1024.0)) / elapsedSec;
          AndroidUtilities.runOnUIThread(() -> listener.onProgress(pct, cur, tot, mbps));
        }
      }
      fos.flush();
    } finally {
      con.disconnect();
    }

    if (downloaded < EXPECTED_MIN_BYTES) {
      throw new Exception("Incomplete download: " + downloaded);
    }
    if (dst.exists()) dst.delete();
    if (!part.renameTo(dst)) {
      throw new Exception("Failed to finalize model file");
    }
    if (listener != null) AndroidUtilities.runOnUIThread(() -> listener.onDone(dst));
    return true;
  }

  private static HttpURLConnection openFollowRedirects(String startUrl, long rangeFrom) throws Exception {
    String url = startUrl;
    for (int hop = 0; hop < 6; hop++) {
      HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
      con.setInstanceFollowRedirects(false);
      con.setConnectTimeout(15000);
      con.setReadTimeout(30000);
      con.setRequestProperty("User-Agent", "DrgGram-AI/1.0");
      if (rangeFrom > 0L) {
        con.setRequestProperty("Range", "bytes=" + rangeFrom + "-");
      }
      int code = con.getResponseCode();
      if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
        String loc = con.getHeaderField("Location");
        con.disconnect();
        if (loc == null || loc.isEmpty()) throw new Exception("Empty redirect");
        url = loc.startsWith("http") ? loc : new URL(new URL(url), loc).toString();
        continue;
      }
      return con;
    }
    throw new Exception("Too many redirects");
  }

  public static void ensureLoadedAsync(final Context ctx, final Runnable onReady, final java.util.function.Consumer<String> onError) {
    exec.execute(() -> {
      if (modelHandle != 0L) {
        if (onReady != null) AndroidUtilities.runOnUIThread(onReady);
        return;
      }
      if (!isNativeAvailable()) {
        if (onError != null) AndroidUtilities.runOnUIThread(() -> onError.accept(DrgLang.get("ai_err_abi")));
        return;
      }
      File f = getModelFile(ctx);
      if (!isModelDownloaded(ctx)) {
        if (onError != null) AndroidUtilities.runOnUIThread(() -> onError.accept(DrgLang.get("ai_need_dl")));
        return;
      }
      int[] cfg = computeAdaptiveParams(ctx);
      long h = nativeLoad(f.getAbsolutePath(), cfg[0], cfg[1], cfg[2], cfg[3]);
      if (h == 0L) {
        final String err = nativeLastError();
        if (onError != null) AndroidUtilities.runOnUIThread(() -> onError.accept(err != null && !err.isEmpty() ? err : "Load failed"));
        return;
      }
      modelHandle = h;
      if (onReady != null) AndroidUtilities.runOnUIThread(onReady);
    });
  }

  public static void generateAsync(final String prompt, final String grammar, final int maxTokens, final float temp,
                                   final TokenCallback onToken, final java.util.function.Consumer<String> onDone) {
    exec.execute(() -> {
      long h = modelHandle;
      if (h == 0L) {
        if (onDone != null) AndroidUtilities.runOnUIThread(() -> onDone.accept(""));
        return;
      }
      String out = nativeGenerate(h, prompt, grammar != null ? grammar : "", maxTokens, temp, onToken);
      if (onDone != null) {
        final String res = out != null ? out : "";
        AndroidUtilities.runOnUIThread(() -> onDone.accept(res));
      }
    });
  }

  public static void abortGeneration() {
    if (nativeLibLoaded) {
      try { nativeAbort(); } catch (Throwable ignored) {}
    }
  }

  public static void unloadModel() {
    exec.execute(() -> {
      long h = modelHandle;
      modelHandle = 0L;
      if (h != 0L && nativeLibLoaded) {
        try { nativeFree(h); } catch (Throwable ignored) {}
      }
    });
  }
}
