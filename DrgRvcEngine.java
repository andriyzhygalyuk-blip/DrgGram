package org.telegram.messenger;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.SystemClock;
import android.widget.Toast;
import org.telegram.ui.ActionBar.AlertDialog;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * 100% Offline Studio 40-48 kHz RVC v2 ONNX engine for DrgGram.
 * - Zero cloud servers, zero quotas, zero internet required after one-time install.
 * - ContentVec-768 (INT8) + FCPE neural F0 pitch tracker (weight-FP16)
 *   + FAISS .index kNN feature retrieval (rvc_knn.onnx, k=8 L2 weighted, protect=0.35)
 *   + studio-trained 40-48 kHz NSF-HiFiGAN voice models (weight-FP16).
 * - Bass-safe F0 stabilizer: octave-jump repair, 5-frame voiced median smoothing
 *   (7-frame median + Gaussian log2 smoothing for Velvet Female),
 *   log2 pitch range compression, and smooth biological register clamping so even
 *   deep bass male voices (70-95 Hz) convert cleanly without childish spikes,
 *   masculine dips, or robotic buzz.
 */
public class DrgRvcEngine {
  private static final String DIR_NAME = "drg_voice_rvc2_studio_v1";
  private static final String READY_FILE = "ready_rvc2_studio_v2.ok";
  private static final String ASSET_KNN = "drg_rvc_knn.onnx";
  private static final String BASE_URL =
      "https://github.com/andriyzhygalyuk-blip/DrgGram/releases/download/rvc-voices-v2/";

  private static final String CV_FILE = "contentvec_q8.onnx";
  private static final String FCPE_FILE = "fcpe_w16.onnx";
  private static final String V01_FILE = "v01_soft_female_eva_40k.onnx";
  private static final String V01_IDX  = "v01_soft_female.idx";
  private static final String V03_FILE = "v03_soft_male_40k.onnx";
  private static final String V04_FILE = "v04_deep_male_40k.onnx";
  private static final String V06_FILE = "v06_child_48k.onnx";
  private static final String V06_IDX  = "v06_child.idx";
  private static final String V11_FILE = "v11_anime_48k.onnx";
  private static final String V11_IDX  = "v11_anime.idx";

  private static final class ModelSpec {
    final String file;
    final String url;
    final long approxBytes;
    final long minBytes;
    ModelSpec(String file, long approxBytes, long minBytes) {
      this.file = file;
      this.url = BASE_URL + file;
      this.approxBytes = approxBytes;
      this.minBytes = minBytes;
    }
  }

  private static final ModelSpec[] ALL_MODELS = {
      new ModelSpec(CV_FILE,  95_224_416L, 85_000_000L),
      new ModelSpec(FCPE_FILE, 22_002_915L, 18_000_000L),
      new ModelSpec(V01_FILE, 55_658_307L, 48_000_000L),
      new ModelSpec(V01_IDX,   3_932_172L,  3_500_000L),
      new ModelSpec(V03_FILE, 55_658_330L, 48_000_000L),
      new ModelSpec(V04_FILE, 55_658_330L, 48_000_000L),
      new ModelSpec(V06_FILE, 58_017_626L, 50_000_000L),
      new ModelSpec(V06_IDX,   3_932_172L,  3_500_000L),
      new ModelSpec(V11_FILE, 58_017_626L, 50_000_000L),
      new ModelSpec(V11_IDX,   3_932_172L,  3_500_000L),
  };

  private static final class VoiceProfile {
    final String synthFile;
    final String idxFile;
    final float indexRate;
    final int outSr;
    final float targetHz;
    final float minHz;
    final float maxHz;
    final float comp;
    final boolean extraSmooth;
    VoiceProfile(String synthFile, String idxFile, float indexRate, int outSr,
                 float targetHz, float minHz, float maxHz, float comp, boolean extraSmooth) {
      this.synthFile = synthFile;
      this.idxFile = idxFile;
      this.indexRate = indexRate;
      this.outSr = outSr;
      this.targetHz = targetHz;
      this.minHz = minHz;
      this.maxHz = maxHz;
      this.comp = comp;
      this.extraSmooth = extraSmooth;
    }
  }

  private static VoiceProfile profileForMode(int mode) {
    switch (mode) {
      case 1:  return new VoiceProfile(V01_FILE, V01_IDX, 0.72f, 40000, 212f, 174f, 256f, 0.72f, false); // Soft Female
      case 2:  return new VoiceProfile(V01_FILE, V01_IDX, 0.74f, 40000, 185f, 160f, 220f, 0.60f, true);  // Velvet Female
      case 3:  return new VoiceProfile(V03_FILE, null,    0.00f, 40000, 126f,  92f, 172f, 0.82f, false); // Soft Male
      case 4:  return new VoiceProfile(V04_FILE, null,    0.00f, 40000,  92f,  68f, 130f, 0.80f, false); // Deep Male
      case 5:  return new VoiceProfile(V03_FILE, null,    0.00f, 40000, 118f,  90f, 155f, 0.65f, false); // Robotic (+ vocoder FX)
      case 6:  return new VoiceProfile(V06_FILE, V06_IDX, 0.65f, 48000, 265f, 215f, 335f, 0.76f, false); // Child
      case 7:  return new VoiceProfile(V04_FILE, null,    0.00f, 40000, 110f,  82f, 150f, 0.80f, false); // Studio Radio (+ FM FX)
      case 8:  return new VoiceProfile(V06_FILE, V06_IDX, 0.55f, 48000, 315f, 255f, 395f, 0.80f, false); // Mickey Mouse (+ cartoon EQ)
      case 9:  return new VoiceProfile(V04_FILE, null,    0.00f, 40000,  72f,  55f, 102f, 0.75f, false); // Demon (+ growl/cavern FX)
      case 10: return new VoiceProfile(V04_FILE, null,    0.00f, 40000, 116f,  86f, 156f, 0.80f, false); // Walkie-Talkie (+ radio FX)
      case 11: return new VoiceProfile(V11_FILE, V11_IDX, 0.65f, 48000, 252f, 205f, 320f, 0.76f, false); // Anime
      case 12: return new VoiceProfile(V04_FILE, null,    0.00f, 40000,  98f,  74f, 136f, 0.80f, false); // Armor Pierced (+ tank FX)
      default: return new VoiceProfile(V01_FILE, V01_IDX, 0.72f, 40000, 212f, 174f, 256f, 0.72f, false);
    }
  }

  private static final int INPUT_SR = 16000;
  private static final int CHUNK_SAMPLES = INPUT_SR * 6;         // 6.0s chunks for long messages
  private static final int MAX_SINGLE_SAMPLES = INPUT_SR * 8;    // 8.0s single pass
  private static final int OVERLAP_SAMPLES = (INPUT_SR * 3) / 10; // 300ms cosine overlap-add
  private static final int FEAT_DIM = 768;
  private static final float VOICELESS_PROTECT = 0.35f;

  private static final double F0_MIN = 50.0;
  private static final double F0_MAX = 1100.0;
  private static final double F0_MEL_MIN = 1127.0 * Math.log(1.0 + F0_MIN / 700.0);
  private static final double F0_MEL_MAX = 1127.0 * Math.log(1.0 + F0_MAX / 700.0);
  private static final double INV_LN2 = 1.0 / Math.log(2.0);

  private static final Object ORT_LOCK = new Object();
  private static OrtEnvironment ortEnv = null;
  private static OrtSession cvSession = null;
  private static OrtSession fcpeSession = null;
  private static OrtSession knnSession = null;
  private static OrtSession synthSession = null;
  private static String loadedSynthFile = null;
  private static String loadedIdxFile = null;
  private static float[] loadedIdxBank = null;
  private static float[] loadedIdxNorm2 = null;
  private static int loadedIdxCount = 0;
  private static long lastOrtUseMs = 0L;
  private static volatile boolean downloading = false;

  private static final Runnable idleCloser = () -> {
    synchronized (ORT_LOCK) {
      if (SystemClock.uptimeMillis() - lastOrtUseMs >= 85_000L) {
        closeAllSessionsLocked();
      }
    }
  };

  private static File modelDir(Context ctx) {
    Context app = ApplicationLoader.applicationContext != null ? ApplicationLoader.applicationContext : ctx;
    return new File(app.getFilesDir(), DIR_NAME);
  }

  public static boolean isInstalled() {
    Context app = ApplicationLoader.applicationContext;
    return app != null && isInstalled(app);
  }

  public static boolean isInstalled(Context ctx) {
    if (ctx == null) return false;
    try {
      File dir = modelDir(ctx);
      if (!new File(dir, READY_FILE).exists()) return false;
      for (ModelSpec ms : ALL_MODELS) {
        File f = new File(dir, ms.file);
        if (!f.exists() || f.length() < ms.minBytes) return false;
      }
      return true;
    } catch (Throwable ignored) {
      return false;
    }
  }

  private static Context safeActivityCtx(Context ctx) {
    Context c = ctx;
    while (c instanceof ContextWrapper && !(c instanceof Activity)) {
      c = ((ContextWrapper) c).getBaseContext();
    }
    return c;
  }

  private static void deleteDirRecursive(File dir) {
    if (dir == null || !dir.exists()) return;
    File[] children = dir.listFiles();
    if (children != null) {
      for (File f : children) {
        if (f.isDirectory()) deleteDirRecursive(f);
        else { try { f.delete(); } catch (Throwable ignored) {} }
      }
    }
    try { dir.delete(); } catch (Throwable ignored) {}
  }

  public static void promptInstallIfNeeded(final Context rawCtx, final int targetMode, final Runnable onReady) {
    if (targetMode <= 0 || isInstalled(rawCtx)) {
      if (onReady != null) onReady.run();
      return;
    }
    final Context ctx = safeActivityCtx(rawCtx);
    try {
      AlertDialog.Builder b = new AlertDialog.Builder(ctx);
      b.setTitle(DrgLang.get("vai_title"));
      b.setMessage(DrgLang.get("vai_prompt_msg"));
      b.setPositiveButton(DrgLang.get("vai_download"), (d, w) -> startFullDownload(ctx, onReady));
      b.setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null);
      b.show();
    } catch (Throwable ignored) {
      DrgPluginManager.toast(DrgLang.get("vai_prompt_msg"));
    }
  }

  private static void startFullDownload(final Context ctx, final Runnable onReady) {
    if (downloading) return;
    downloading = true;

    Context app0 = ApplicationLoader.applicationContext != null ? ApplicationLoader.applicationContext : ctx;
    File dir0 = modelDir(app0);
    long remainingEst = 0L;
    for (ModelSpec ms : ALL_MODELS) {
      File dst0 = new File(dir0, ms.file);
      if (!dst0.exists() || dst0.length() < ms.minBytes) {
        remainingEst += ms.approxBytes;
      }
    }
    if (remainingEst <= 0L) {
      for (ModelSpec ms : ALL_MODELS) remainingEst += ms.approxBytes;
    }
    final long totalFinalEst = remainingEst;
    final boolean[] cancelled = {false};

    DrgVoiceProgress.show(
        ctx,
        DrgLang.get("vai_downloading"),
        String.format("0 / %.0f MB", totalFinalEst / 1048576f),
        () -> cancelled[0] = true
    );

    new Thread(() -> {
      boolean ok = false;
      try {
        Context app = ApplicationLoader.applicationContext != null ? ApplicationLoader.applicationContext : ctx;
        // Reclaim storage from all previous voice model caches automatically
        try { deleteDirRecursive(new File(app.getFilesDir(), "drg_voice_chatterbox_v1")); } catch (Throwable ignored) {}
        try { deleteDirRecursive(new File(app.getFilesDir(), "drg_voice_knnvc_v1")); } catch (Throwable ignored) {}
        try { deleteDirRecursive(new File(app.getFilesDir(), "drg_voice_meanvc2_v1")); } catch (Throwable ignored) {}
        try { deleteDirRecursive(new File(app.getFilesDir(), "drg_voice_rvc_v2")); } catch (Throwable ignored) {}
        try { deleteDirRecursive(new File(app.getFilesDir(), "drg_voice_facodec_v2")); } catch (Throwable ignored) {}
        try { deleteDirRecursive(new File(app.getFilesDir(), "drg_voice_ov2_studio")); } catch (Throwable ignored) {}
        try { deleteDirRecursive(new File(app.getFilesDir(), "drg_voice_ai")); } catch (Throwable ignored) {}

        File dir = modelDir(app);
        if (!dir.exists()) dir.mkdirs();
        // Clean superseded v01/v02 models if upgrading from previous pack
        try {
          File oldV01 = new File(dir, "v01_soft_female_40k.onnx");
          if (oldV01.exists()) oldV01.delete();
          File oldV02 = new File(dir, "v02_velvet_female_40k.onnx");
          if (oldV02.exists()) oldV02.delete();
          File oldV02Idx = new File(dir, "v02_velvet_female.idx");
          if (oldV02Idx.exists()) oldV02Idx.delete();
        } catch (Throwable ignored) {}

        List<ModelSpec> toFetch = new ArrayList<>();
        for (ModelSpec ms : ALL_MODELS) {
          File dst = new File(dir, ms.file);
          if (!dst.exists() || dst.length() < ms.minBytes) {
            toFetch.add(ms);
          }
        }

        long doneBefore = 0L;
        for (int i = 0; i < toFetch.size(); i++) {
          if (cancelled[0]) break;
          ModelSpec ms = toFetch.get(i);
          File dst = new File(dir, ms.file);
          boolean oneOk = downloadOne(ms, dst, doneBefore, totalFinalEst, i + 1, toFetch.size(), cancelled);
          if (!oneOk) {
            throw new RuntimeException("Failed downloading " + ms.file);
          }
          doneBefore += dst.length();
        }

        if (!cancelled[0]) {
          try (FileOutputStream fos = new FileOutputStream(new File(dir, READY_FILE))) {
            fos.write("rvc2_studio_idx_v2_ok".getBytes("UTF-8"));
          }
          ok = isInstalled(app);
        }
      } catch (Throwable t) {
        FileLog.e("DrgRvcEngine: download failed", t);
        ok = false;
      } finally {
        downloading = false;
      }

      final boolean finalOk = ok;
      if (finalOk && !cancelled[0]) {
        DrgVoiceProgress.completeAndDismiss();
      } else {
        DrgVoiceProgress.dismiss();
      }
      DrgPluginManager.H.post(() -> {
        if (cancelled[0]) return;
        if (finalOk) {
          Toast.makeText(ApplicationLoader.applicationContext, DrgLang.get("vai_ready"), Toast.LENGTH_LONG).show();
          if (onReady != null) onReady.run();
        } else {
          Toast.makeText(ApplicationLoader.applicationContext, DrgLang.get("vai_err"), Toast.LENGTH_LONG).show();
        }
      });
    }, "DrgVoiceDownload").start();
  }

  private static boolean downloadOne(
      ModelSpec ms, File dst, long doneBefore, long totalEst,
      int idx, int totalCount, boolean[] cancelled) {
    File part = new File(dst.getParentFile(), dst.getName() + ".part");
    HttpURLConnection conn = null;
    try {
      String curUrl = ms.url;
      for (int hop = 0; hop < 8; hop++) {
        conn = (HttpURLConnection) new URL(curUrl).openConnection();
        conn.setConnectTimeout(25000);
        conn.setReadTimeout(60000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "DrgGram-Android");
        int code = conn.getResponseCode();
        if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
          String loc = conn.getHeaderField("Location");
          conn.disconnect();
          if (loc == null || loc.isEmpty()) return false;
          curUrl = loc;
          continue;
        }
        if (code != 200) return false;
        break;
      }
      if (conn == null) return false;
      long curBytes = 0L;
      long lastUiMs = 0L;
      try (InputStream is = new BufferedInputStream(conn.getInputStream(), 65536);
           BufferedOutputStream os = new BufferedOutputStream(new FileOutputStream(part), 65536)) {
        byte[] buf = new byte[65536];
        int n;
        while ((n = is.read(buf)) > 0) {
          if (cancelled[0]) {
            part.delete();
            return false;
          }
          os.write(buf, 0, n);
          curBytes += n;
          long now = SystemClock.uptimeMillis();
          if (now - lastUiMs >= 90L) {
            lastUiMs = now;
            final long d = doneBefore + curBytes;
            final int pct = (int) Math.min(99L, (d * 100L) / Math.max(1L, totalEst));
            DrgVoiceProgress.update(pct, String.format("%d/%d • %.0f / %.0f MB", idx, totalCount, d / 1048576f, totalEst / 1048576f));
          }
        }
        os.flush();
      }
      if (part.length() < ms.minBytes) {
        part.delete();
        return false;
      }
      if (dst.exists()) dst.delete();
      return part.renameTo(dst);
    } catch (Throwable t) {
      FileLog.e("DrgRvcEngine: downloadOne error " + ms.file, t);
      part.delete();
      return false;
    } finally {
      if (conn != null) conn.disconnect();
    }
  }

  // ===== ORT SESSION MANAGEMENT (LOW-RAM SINGLE-SYNTH + SINGLE-INDEX CACHE) =====

  private static OrtSession.SessionOptions buildSessionOptions() throws Exception {
    OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
    opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
    int cores = Runtime.getRuntime().availableProcessors();
    int threads = (cores >= 6) ? 4 : Math.max(2, Math.min(4, cores));
    opts.setIntraOpNumThreads(threads);
    opts.setInterOpNumThreads(1);
    return opts;
  }

  private static void closeSynthLocked() {
    if (synthSession != null) {
      try { synthSession.close(); } catch (Throwable ignored) {}
      synthSession = null;
      loadedSynthFile = null;
    }
  }

  private static void clearIndexBankLocked() {
    loadedIdxFile = null;
    loadedIdxBank = null;
    loadedIdxNorm2 = null;
    loadedIdxCount = 0;
  }

  private static void closeAllSessionsLocked() {
    if (cvSession != null) {
      try { cvSession.close(); } catch (Throwable ignored) {}
      cvSession = null;
    }
    if (fcpeSession != null) {
      try { fcpeSession.close(); } catch (Throwable ignored) {}
      fcpeSession = null;
    }
    if (knnSession != null) {
      try { knnSession.close(); } catch (Throwable ignored) {}
      knnSession = null;
    }
    closeSynthLocked();
    clearIndexBankLocked();
  }

  private static void ensureEnvLocked() {
    if (ortEnv == null) ortEnv = OrtEnvironment.getEnvironment();
  }

  private static void ensureBaseSessionsLocked() throws Exception {
    ensureEnvLocked();
    Context app = ApplicationLoader.applicationContext;
    File dir = modelDir(app);
    if (cvSession == null) {
      File f = new File(dir, CV_FILE);
      try (OrtSession.SessionOptions opts = buildSessionOptions()) {
        cvSession = ortEnv.createSession(f.getAbsolutePath(), opts);
      } catch (Throwable t) {
        throw new RuntimeException("[rvc_cv_load] " + t.getMessage(), t);
      }
    }
    if (fcpeSession == null) {
      File f = new File(dir, FCPE_FILE);
      try (OrtSession.SessionOptions opts = buildSessionOptions()) {
        fcpeSession = ortEnv.createSession(f.getAbsolutePath(), opts);
      } catch (Throwable t) {
        throw new RuntimeException("[rvc_fcpe_load] " + t.getMessage(), t);
      }
    }
    touchIdleTimerLocked();
  }

  private static void ensureKnnSessionLocked() throws Exception {
    ensureEnvLocked();
    if (knnSession != null) return;
    Context app = ApplicationLoader.applicationContext;
    byte[] bytes;
    try (InputStream is = app.getAssets().open(ASSET_KNN);
         ByteArrayOutputStream bos = new ByteArrayOutputStream(4096)) {
      byte[] buf = new byte[4096];
      int n;
      while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
      bytes = bos.toByteArray();
    } catch (Throwable t) {
      throw new RuntimeException("[rvc_knn_asset] " + t.getMessage(), t);
    }
    try (OrtSession.SessionOptions opts = buildSessionOptions()) {
      knnSession = ortEnv.createSession(bytes, opts);
    } catch (Throwable t) {
      throw new RuntimeException("[rvc_knn_load] " + t.getMessage(), t);
    }
  }

  private static float halfToFloat(int hbits) {
    int mant = hbits & 0x03ff;
    int exp = hbits & 0x7c00;
    if (exp == 0x7c00) {
      exp = 0x3fc00;
    } else if (exp != 0) {
      exp += 0x1c000;
      if (mant == 0 && exp > 0x1c400) {
        return Float.intBitsToFloat(((hbits & 0x8000) << 16) | (exp << 13));
      }
    } else if (mant != 0) {
      exp = 0x1c400;
      do {
        mant <<= 1;
        exp -= 0x400;
      } while ((mant & 0x400) == 0);
      mant &= 0x3ff;
    }
    return Float.intBitsToFloat(((hbits & 0x8000) << 16) | ((exp | mant) << 13));
  }

  private static void ensureIndexBankLocked(String idxFile) throws Exception {
    if (idxFile == null) {
      return;
    }
    if (idxFile.equals(loadedIdxFile) && loadedIdxBank != null && loadedIdxCount > 0) {
      return;
    }
    clearIndexBankLocked();
    Context app = ApplicationLoader.applicationContext;
    File f = new File(modelDir(app), idxFile);
    if (!f.exists() || f.length() < 1024) return;
    byte[] raw = new byte[(int) f.length()];
    try (FileInputStream fis = new FileInputStream(f)) {
      int off = 0, n;
      while (off < raw.length && (n = fis.read(raw, off, raw.length - off)) > 0) off += n;
    }
    ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
    if (raw.length < 16 || bb.get() != 'D' || bb.get() != 'R' || bb.get() != 'I' || bb.get() != 'X') {
      throw new RuntimeException("[rvc_idx] invalid magic in " + idxFile);
    }
    int nVecs = bb.getInt();
    int dim = bb.getInt();
    if (dim != FEAT_DIM || nVecs <= 0 || raw.length < 12 + nVecs * dim * 2) {
      throw new RuntimeException("[rvc_idx] bad shape " + nVecs + "x" + dim);
    }
    float[] bank = new float[nVecs * dim];
    float[] norm2 = new float[nVecs];
    for (int i = 0; i < nVecs; i++) {
      float sumSq = 0.0f;
      int base = i * dim;
      for (int d = 0; d < dim; d++) {
        float v = halfToFloat(bb.getShort() & 0xFFFF);
        bank[base + d] = v;
        sumSq += v * v;
      }
      norm2[i] = sumSq;
    }
    loadedIdxBank = bank;
    loadedIdxNorm2 = norm2;
    loadedIdxCount = nVecs;
    loadedIdxFile = idxFile;
  }

  private static void ensureSynthLocked(String synthFile) throws Exception {
    ensureEnvLocked();
    if (synthSession != null && synthFile.equals(loadedSynthFile)) {
      touchIdleTimerLocked();
      return;
    }
    closeSynthLocked();
    Context app = ApplicationLoader.applicationContext;
    File f = new File(modelDir(app), synthFile);
    try (OrtSession.SessionOptions opts = buildSessionOptions()) {
      synthSession = ortEnv.createSession(f.getAbsolutePath(), opts);
      loadedSynthFile = synthFile;
    } catch (Throwable t) {
      throw new RuntimeException("[rvc_synth_load] " + t.getMessage(), t);
    }
    touchIdleTimerLocked();
  }

  private static void touchIdleTimerLocked() {
    lastOrtUseMs = SystemClock.uptimeMillis();
    DrgPluginManager.H.removeCallbacks(idleCloser);
    DrgPluginManager.H.postDelayed(idleCloser, 90_000L);
  }

  // ===== PUBLIC CONVERSION API =====

  public static final class ConvertedAudio {
    public final float[] samples;
    public final int sampleRate;
    public ConvertedAudio(float[] samples, int sampleRate) {
      this.samples = samples;
      this.sampleRate = sampleRate;
    }
  }

  public static ConvertedAudio convert(short[] inPcm, int inSr, int mode, AtomicBoolean cancelFlag) throws Exception {
    DrgVoiceProgress.update(4, 12, DrgLang.get("vai_stage_prep"));
    float[] audio16 = resampleShortToFloat(inPcm, inSr, INPUT_SR);
    if (audio16.length < 2400) return null; // < 0.15s
    if (cancelFlag != null && cancelFlag.get()) return null;

    // Pad tiny recordings to at least 0.25s (T >= 25 > 11 required by dynamic relative attention)
    if (audio16.length < 4000) {
      audio16 = Arrays.copyOf(audio16, 4000);
    }

    // Clean 75 Hz HPF removes phone-mic bass rumble without chopping quiet consonants
    applyHpf75Hz(audio16);
    prepareCleanInput(audio16);

    VoiceProfile prof = profileForMode(mode);
    float totalSec = audio16.length / (float) INPUT_SR;

    // Plan chunk spans (single pass up to 8.0s; 6.0s overlapping chunks for longer messages)
    List<int[]> spans = new ArrayList<>();
    if (audio16.length <= MAX_SINGLE_SAMPLES) {
      spans.add(new int[]{0, audio16.length});
    } else {
      int step = CHUNK_SAMPLES - OVERLAP_SAMPLES;
      for (int s = 0; s < audio16.length; s += step) {
        int e = Math.min(audio16.length, s + CHUNK_SAMPLES);
        if (audio16.length - e < INPUT_SR + OVERLAP_SAMPLES) {
          e = audio16.length;
        }
        if (e - s < 3200) break;
        spans.add(new int[]{s, e});
        if (e >= audio16.length) break;
      }
    }
    int totalChunks = spans.size();
    if (totalChunks == 0) return null;

    float[] finalOut;

    synchronized (ORT_LOCK) {
      DrgVoiceProgress.update(12, 20, DrgLang.get("vai_stage_prep"));
      ensureBaseSessionsLocked();
      if (cancelFlag != null && cancelFlag.get()) return null;

      // Stage 1: ContentVec-768 + FCPE across all chunks to measure true global speaker median F0
      List<float[]> chunkFeats = new ArrayList<>(totalChunks);
      List<Integer> chunkT50 = new ArrayList<>(totalChunks);
      List<float[]> chunkF0 = new ArrayList<>(totalChunks);
      List<Float> allVoicedF0 = new ArrayList<>(512);

      for (int i = 0; i < totalChunks; i++) {
        if (cancelFlag != null && cancelFlag.get()) return null;
        int[] sp = spans.get(i);
        float[] seg = (sp[0] == 0 && sp[1] == audio16.length)
            ? audio16
            : Arrays.copyOfRange(audio16, sp[0], sp[1]);

        int p1 = 20 + (i * 18) / totalChunks;
        int p2 = 20 + ((i + 1) * 18) / totalChunks;
        DrgVoiceProgress.update(p1, Math.max(p1 + 2, p2), String.format("0.0 / %.1f s", totalSec));

        FeatResult fr = runContentVecLocked(seg);
        if (cancelFlag != null && cancelFlag.get()) return null;
        float[] f0 = runFcpeLocked(seg);
        if (cancelFlag != null && cancelFlag.get()) return null;

        chunkFeats.add(fr.flatFeats);
        chunkT50.add(fr.frames);
        chunkF0.add(f0);
        for (float hz : f0) {
          if (hz > 42.0f && hz < 550.0f) allVoicedF0.add(hz);
        }
      }

      // Compute speaker's true global median F0 (works from 65 Hz deep bass to 260 Hz soprano!)
      float globalMedF0 = 105.0f;
      if (allVoicedF0.size() >= 6) {
        float[] vals = new float[allVoicedF0.size()];
        for (int i = 0; i < vals.length; i++) vals[i] = allVoicedF0.get(i);
        Arrays.sort(vals);
        globalMedF0 = vals[vals.length / 2];
      }

      // Stage 2: Load FAISS .idx bank (if voice has one) + studio 40-48 kHz NSF-HiFiGAN synth
      DrgVoiceProgress.update(38, 46, DrgLang.get("vai_stage_prep"));
      boolean useIndex = (prof.idxFile != null && prof.indexRate > 0.01f);
      if (useIndex) {
        ensureKnnSessionLocked();
        ensureIndexBankLocked(prof.idxFile);
        useIndex = (loadedIdxBank != null && loadedIdxCount > 0);
      }
      ensureSynthLocked(prof.synthFile);
      if (cancelFlag != null && cancelFlag.get()) return null;

      if (totalChunks == 1) {
        String timeSub = String.format("%.1f / %.1f s", totalSec, totalSec);
        DrgVoiceProgress.update(46, 89, timeSub);
        float[] ret50 = useIndex ? runIndexRetrievalLocked(chunkFeats.get(0), chunkT50.get(0)) : null;
        float[] wav = runSynthLocked(chunkFeats.get(0), ret50, chunkT50.get(0), chunkF0.get(0), globalMedF0, prof);
        if (cancelFlag != null && cancelFlag.get()) return null;
        if (wav == null || wav.length < 1000) return null;
        DrgVoiceProgress.update(90, 92, timeSub);
        finalOut = wav;
      } else {
        double srScale = (double) prof.outSr / INPUT_SR;
        int totalOutEst = (int) Math.round(audio16.length * srScale) + prof.outSr;
        float[] outAccum = new float[totalOutEst];
        float[] weightAccum = new float[totalOutEst];
        int maxWritten = (int) Math.round(audio16.length * srScale);
        int outOverlap = (int) Math.round(OVERLAP_SAMPLES * srScale);

        for (int i = 0; i < totalChunks; i++) {
          if (cancelFlag != null && cancelFlag.get()) return null;
          int[] sp = spans.get(i);
          int outStart = (int) Math.round(sp[0] * srScale);
          int outSegExpected = (int) Math.round((sp[1] - sp[0]) * srScale);

          int cStart = 46 + (i * 44) / totalChunks;
          int cEnd = Math.min(90, 46 + ((i + 1) * 44) / totalChunks);
          String timeSub = String.format("%.1f / %.1f s", Math.min(totalSec, sp[1] / (float) INPUT_SR), totalSec);
          DrgVoiceProgress.update(cStart, Math.max(cStart + 2, cEnd - 1), timeSub);

          float[] ret50 = useIndex ? runIndexRetrievalLocked(chunkFeats.get(i), chunkT50.get(i)) : null;
          float[] wav = runSynthLocked(chunkFeats.get(i), ret50, chunkT50.get(i), chunkF0.get(i), globalMedF0, prof);
          if (cancelFlag != null && cancelFlag.get()) return null;
          if (wav == null || wav.length == 0) continue;

          int copyLen = (i == totalChunks - 1)
              ? Math.min(wav.length, outAccum.length - outStart)
              : Math.min(outSegExpected, Math.min(wav.length, outAccum.length - outStart));
          int fade = Math.min(outOverlap, copyLen / 4);
          for (int k = 0; k < copyLen; k++) {
            float w = 1.0f;
            if (i > 0 && k < fade) {
              w = (float) (0.5 - 0.5 * Math.cos(Math.PI * k / fade));
            } else if (i < totalChunks - 1 && k >= copyLen - fade) {
              int rem = copyLen - 1 - k;
              w = (float) (0.5 - 0.5 * Math.cos(Math.PI * rem / fade));
            }
            outAccum[outStart + k] += wav[k] * w;
            weightAccum[outStart + k] += w;
          }
          if (outStart + copyLen > maxWritten) maxWritten = outStart + copyLen;
          DrgVoiceProgress.update(cEnd, Math.min(92, cEnd + 2), timeSub);
        }

        int outLen = Math.min(maxWritten, outAccum.length);
        finalOut = new float[outLen];
        for (int i = 0; i < outLen; i++) {
          finalOut[i] = weightAccum[i] > 1e-4f ? (outAccum[i] / weightAccum[i]) : outAccum[i];
        }
      }
      touchIdleTimerLocked();
    }

    return new ConvertedAudio(finalOut, prof.outSr);
  }

  private static final class FeatResult {
    final float[] flatFeats;
    final int frames;
    FeatResult(float[] flatFeats, int frames) {
      this.flatFeats = flatFeats;
      this.frames = frames;
    }
  }

  private static FeatResult runContentVecLocked(float[] audio16) throws Exception {
    long[] mask = new long[audio16.length];
    Arrays.fill(mask, 1L);
    try (OnnxTensor inWav = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(audio16), new long[]{1, audio16.length});
         OnnxTensor inMask = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(mask), new long[]{1, audio16.length})) {
      Map<String, OnnxTensor> ins = new HashMap<>(2);
      ins.put("input_values", inWav);
      ins.put("attention_mask", inMask);
      try (OrtSession.Result res = cvSession.run(ins)) {
        OnnxTensor outT = (OnnxTensor) res.get(0);
        long[] shape = outT.getInfo().getShape();
        int frames = (shape != null && shape.length >= 2) ? (int) shape[1] : 0;
        if (frames <= 0) throw new RuntimeException("[rvc_cv_run] empty frames");
        FloatBuffer fb = outT.getFloatBuffer();
        float[] flat = new float[frames * FEAT_DIM];
        fb.get(flat, 0, Math.min(flat.length, fb.remaining()));
        return new FeatResult(flat, frames);
      }
    } catch (Throwable t) {
      throw new RuntimeException("[rvc_cv_run] " + t.getMessage(), t);
    }
  }

  private static float[] runFcpeLocked(float[] audio16) throws Exception {
    try (OnnxTensor inAudio = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(audio16), new long[]{1, audio16.length, 1})) {
      Map<String, OnnxTensor> ins = new HashMap<>(1);
      ins.put("audio", inAudio);
      try (OrtSession.Result res = fcpeSession.run(ins)) {
        OnnxTensor outT = (OnnxTensor) res.get(0);
        FloatBuffer fb = outT.getFloatBuffer();
        float[] f0 = new float[fb.remaining()];
        fb.get(f0);
        return f0;
      }
    } catch (Throwable t) {
      throw new RuntimeException("[rvc_fcpe_run] " + t.getMessage(), t);
    }
  }

  private static float[] runIndexRetrievalLocked(float[] flatFeats50, int frames50) throws Exception {
    if (knnSession == null || loadedIdxBank == null || loadedIdxCount <= 0) return null;
    try (OnnxTensor tQuery = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(flatFeats50), new long[]{frames50, FEAT_DIM});
         OnnxTensor tBank = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(loadedIdxBank), new long[]{loadedIdxCount, FEAT_DIM});
         OnnxTensor tNorm = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(loadedIdxNorm2), new long[]{1, loadedIdxCount})) {
      Map<String, OnnxTensor> ins = new HashMap<>(4);
      ins.put("query", tQuery);
      ins.put("bank", tBank);
      ins.put("bank_norm2", tNorm);
      try (OrtSession.Result res = knnSession.run(ins)) {
        OnnxTensor outT = (OnnxTensor) res.get(0);
        FloatBuffer fb = outT.getFloatBuffer();
        float[] ret = new float[frames50 * FEAT_DIM];
        fb.get(ret, 0, Math.min(ret.length, fb.remaining()));
        return ret;
      }
    } catch (Throwable t) {
      FileLog.e("DrgRvcEngine: knn index retrieval fallback", t);
      return null;
    }
  }

  /**
   * Bass-safe F0 converter:
   * 1. Repairs octave-up (>1.62x med) and octave-down (<0.58x med) glitches common on deep bass mics.
   * 2. 5-frame median smoothing on voiced frames eliminates 1-2 frame robotic pitch spikes.
   * 3. Shifts in log2 (semitone) space with gentle range compression (prof.comp) and smooth
   *    tanh biological clamping into [prof.minHz .. prof.maxHz].
   */
  private static float[] stabilizeBassF0(float[] f0Raw, int T, float globalMedF0, VoiceProfile prof) {
    float[] f = new float[T];
    float med = Math.max(50.0f, globalMedF0);
    // 1. Octave repair
    for (int i = 0; i < T; i++) {
      float v = f0Raw[i];
      if (v > 40.0f) {
        while (v > med * 1.62f && v * 0.5f >= 45.0f) v *= 0.5f;
        while (v < med * 0.58f && v * 2.0f <= 500.0f) v *= 2.0f;
        f[i] = v;
      }
    }
    // 2. Voiced median smoothing (5-frame default; 7-frame + 3-frame Gaussian log2 for Velvet Female)
    float[] sm = new float[T];
    int rad = prof.extraSmooth ? 3 : 2;
    float[] win = new float[rad * 2 + 1];
    for (int i = 0; i < T; i++) {
      if (f[i] > 40.0f) {
        int cnt = 0;
        int lo = Math.max(0, i - rad);
        int hi = Math.min(T - 1, i + rad);
        for (int j = lo; j <= hi; j++) {
          if (f[j] > 40.0f) win[cnt++] = f[j];
        }
        if (cnt >= 3) {
          Arrays.sort(win, 0, cnt);
          sm[i] = win[cnt >> 1];
        } else {
          sm[i] = f[i];
        }
      }
    }
    if (prof.extraSmooth) {
      float[] sm2 = Arrays.copyOf(sm, T);
      for (int i = 1; i < T - 1; i++) {
        if (sm[i] > 40.0f && sm[i - 1] > 40.0f && sm[i + 1] > 40.0f) {
          double l0 = Math.log(sm[i - 1]) * INV_LN2;
          double l1 = Math.log(sm[i]) * INV_LN2;
          double l2 = Math.log(sm[i + 1]) * INV_LN2;
          sm2[i] = (float) Math.pow(2.0, 0.25 * l0 + 0.50 * l1 + 0.25 * l2);
        }
      }
      sm = sm2;
    }
    // 3. Log2 shift + compression + smooth tanh biological register clamp
    double logMed = Math.log(med) * INV_LN2;
    double logTgt = Math.log(prof.targetHz) * INV_LN2;
    double logMin = Math.log(prof.minHz) * INV_LN2;
    double logMax = Math.log(prof.maxHz) * INV_LN2;
    double halfSpan = Math.max(0.05, 0.5 * (logMax - logMin));
    double midLog = 0.5 * (logMax + logMin);

    float[] out = new float[T];
    for (int i = 0; i < T; i++) {
      float v = sm[i];
      if (v > 40.0f) {
        double delta = (Math.log(v) * INV_LN2 - logMed) * prof.comp;
        double rawLog = logTgt + delta;
        double rel = (rawLog - midLog) / halfSpan;
        double clampedLog = midLog + halfSpan * Math.tanh(rel);
        out[i] = (float) Math.pow(2.0, clampedLog);
      }
    }
    return out;
  }

  private static float[] runSynthLocked(
      float[] flatFeats50, float[] retFeats50, int frames50,
      float[] f0Raw, float globalMedF0, VoiceProfile prof) throws Exception {
    int frames100 = frames50 * 2;
    int T = Math.min(frames100, f0Raw.length);
    if (T < 12) return null;

    // 2x nearest upsample (50 Hz -> 100 Hz) + FAISS .index blending with voiceless consonant protection
    float[] feats100 = new float[T * FEAT_DIM];
    boolean hasRet = (retFeats50 != null && retFeats50.length >= frames50 * FEAT_DIM && prof.indexRate > 0.01f);
    for (int t = 0; t < T; t++) {
      int srcOff = (t >> 1) * FEAT_DIM;
      int dstOff = t * FEAT_DIM;
      if (hasRet) {
        float effRate = (f0Raw[t] > 40.0f) ? prof.indexRate : (prof.indexRate * VOICELESS_PROTECT);
        float keep = 1.0f - effRate;
        for (int d = 0; d < FEAT_DIM; d++) {
          feats100[dstOff + d] = keep * flatFeats50[srcOff + d] + effRate * retFeats50[srcOff + d];
        }
      } else {
        System.arraycopy(flatFeats50, srcOff, feats100, dstOff, FEAT_DIM);
      }
    }

    // Bass-safe stabilized F0 + exact RVC mel-coarse quantization (1..255)
    float[] pitchf = stabilizeBassF0(f0Raw, T, globalMedF0, prof);
    long[] pitch = new long[T];
    double melSpan = F0_MEL_MAX - F0_MEL_MIN;
    for (int t = 0; t < T; t++) {
      float hz = pitchf[t];
      if (hz > 0.0f) {
        double mel = 1127.0 * Math.log(1.0 + hz / 700.0);
        double q = (mel - F0_MEL_MIN) * 254.0 / melSpan + 1.0;
        long qi = Math.round(q);
        if (qi < 1L) qi = 1L;
        else if (qi > 255L) qi = 255L;
        pitch[t] = qi;
      } else {
        pitch[t] = 1L;
      }
    }

    try (OnnxTensor tFeats = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(feats100), new long[]{1, T, FEAT_DIM});
         OnnxTensor tLen = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(new long[]{T}), new long[]{1});
         OnnxTensor tPitch = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(pitch), new long[]{1, T});
         OnnxTensor tPitchf = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(pitchf), new long[]{1, T});
         OnnxTensor tSid = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(new long[]{0L}), new long[]{1})) {
      Map<String, OnnxTensor> ins = new HashMap<>(6);
      ins.put("feats", tFeats);
      ins.put("p_len", tLen);
      ins.put("pitch", tPitch);
      ins.put("pitchf", tPitchf);
      ins.put("sid", tSid);
      try (OrtSession.Result res = synthSession.run(ins)) {
        OnnxTensor outT = (OnnxTensor) res.get(0);
        FloatBuffer fb = outT.getFloatBuffer();
        float[] wav = new float[fb.remaining()];
        fb.get(wav);
        return wav;
      }
    } catch (Throwable t) {
      throw new RuntimeException("[rvc_synth_run] " + t.getMessage(), t);
    }
  }

  // ===== AUDIO CONDITIONING (75 Hz HPF + ANTI-ALIASED CUBIC RESAMPLING) =====

  private static void applyHpf75Hz(float[] x) {
    if (x == null || x.length == 0) return;
    double w0 = 2.0 * Math.PI * 75.0 / INPUT_SR;
    double cs = Math.cos(w0);
    double al = Math.sin(w0) / (2.0 * 0.70710678);
    double a0 = 1.0 + al;
    double b0 = ((1.0 + cs) * 0.5) / a0;
    double b1 = (-(1.0 + cs)) / a0;
    double b2 = b0;
    double a1 = (-2.0 * cs) / a0;
    double a2 = (1.0 - al) / a0;
    double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
    for (int i = 0; i < x.length; i++) {
      double xi = x[i];
      double yi = b0 * xi + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
      x2 = x1; x1 = xi;
      y2 = y1; y1 = yi;
      x[i] = (float) yi;
    }
  }

  private static void prepareCleanInput(float[] x) {
    if (x == null || x.length == 0) return;
    double mean = 0.0;
    float peak = 0f;
    for (float v : x) {
      mean += v;
      float a = Math.abs(v);
      if (a > peak) peak = a;
    }
    float dc = (float) (mean / x.length);
    float gain = (peak > 0.005f && peak < 0.22f) ? Math.min(3.2f, 0.42f / peak) : 1.0f;
    for (int i = 0; i < x.length; i++) {
      float v = (x[i] - dc) * gain;
      if (v > 0.99f) v = 0.99f;
      else if (v < -0.99f) v = -0.99f;
      x[i] = v;
    }
  }

  private static float cubicAt(float[] x, double pos) {
    int n = x.length;
    int i1 = (int) Math.floor(pos);
    float t = (float) (pos - i1);
    float p0 = x[Math.max(0, Math.min(n - 1, i1 - 1))];
    float p1 = x[Math.max(0, Math.min(n - 1, i1))];
    float p2 = x[Math.max(0, Math.min(n - 1, i1 + 1))];
    float p3 = x[Math.max(0, Math.min(n - 1, i1 + 2))];
    float a = -0.5f * p0 + 1.5f * p1 - 1.5f * p2 + 0.5f * p3;
    float b = p0 - 2.5f * p1 + 2.0f * p2 - 0.5f * p3;
    float c = -0.5f * p0 + 0.5f * p2;
    return ((a * t + b) * t + c) * t + p1;
  }

  private static float[] resampleShortToFloat(short[] in, int inSr, int outSr) {
    if (in == null || in.length == 0) return new float[0];
    int sr = inSr > 0 ? inSr : 48000;
    float[] f = new float[in.length];
    for (int i = 0; i < in.length; i++) f[i] = in[i] / 32768.0f;
    if (sr == outSr) return f;
    // Anti-aliasing 7-tap lowpass before downsampling (48k -> 16k)
    if (sr > outSr) {
      float[] lp = new float[f.length];
      int n = f.length;
      if (n >= 7) {
        lp[0] = f[0];
        lp[1] = 0.25f * f[0] + 0.5f * f[1] + 0.25f * f[2];
        lp[2] = 0.125f * f[0] + 0.25f * f[1] + 0.25f * f[2] + 0.25f * f[3] + 0.125f * f[4];
        for (int i = 3; i < n - 3; i++) {
          lp[i] = 0.03125f * (f[i - 3] + f[i + 3])
              + 0.125f * (f[i - 2] + f[i + 2])
              + 0.21875f * (f[i - 1] + f[i + 1])
              + 0.25f * f[i];
        }
        lp[n - 3] = 0.125f * f[n - 5] + 0.25f * f[n - 4] + 0.25f * f[n - 3] + 0.25f * f[n - 2] + 0.125f * f[n - 1];
        lp[n - 2] = 0.25f * f[n - 3] + 0.5f * f[n - 2] + 0.25f * f[n - 1];
        lp[n - 1] = f[n - 1];
        f = lp;
      }
    }
    int outLen = Math.max(1, (int) Math.round((double) in.length * outSr / sr));
    float[] out = new float[outLen];
    double ratio = (double) sr / outSr;
    for (int i = 0; i < outLen; i++) {
      out[i] = cubicAt(f, i * ratio);
    }
    return out;
  }
}
