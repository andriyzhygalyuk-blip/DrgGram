package org.telegram.messenger;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.SystemClock;
import android.widget.Toast;
import org.telegram.ui.ActionBar.AlertDialog;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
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
 * - Uses language-agnostic ContentVec-768 (INT8) + FCPE neural F0 pitch tracker (weight-FP16)
 *   + dedicated studio-trained 40-48 kHz NSF-HiFiGAN voice models (weight-FP16).
 * - Automatically detects the speaker's median F0 and shifts cleanly to each target voice's
 *   natural pitch register (prevents chipmunk/masculine artifacts across all speakers).
 * - Preserves every Ukrainian, English, and multilingual phoneme (R, Ch, Sh, S, H, etc.).
 * - Single-synth session cache keeps RAM low (~250 MB) and automatically frees on idle.
 * - Automatically deletes all legacy voice model caches on install.
 */
public class DrgRvcEngine {
  private static final String DIR_NAME = "drg_voice_rvc2_studio_v1";
  private static final String READY_FILE = "ready_rvc2_studio_v1.ok";
  private static final String BASE_URL =
      "https://github.com/andriyzhygalyuk-blip/DrgGram/releases/download/rvc-voices-v2/";

  private static final String CV_FILE = "contentvec_q8.onnx";
  private static final String FCPE_FILE = "fcpe_w16.onnx";
  private static final String V01_FILE = "v01_soft_female_40k.onnx";
  private static final String V02_FILE = "v02_velvet_female_40k.onnx";
  private static final String V03_FILE = "v03_soft_male_40k.onnx";
  private static final String V04_FILE = "v04_deep_male_40k.onnx";
  private static final String V06_FILE = "v06_child_48k.onnx";
  private static final String V11_FILE = "v11_anime_48k.onnx";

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
      new ModelSpec(CV_FILE, 95_224_416L, 85_000_000L),
      new ModelSpec(FCPE_FILE, 22_002_915L, 18_000_000L),
      new ModelSpec(V01_FILE, 55_658_330L, 48_000_000L),
      new ModelSpec(V02_FILE, 55_658_330L, 48_000_000L),
      new ModelSpec(V03_FILE, 55_658_330L, 48_000_000L),
      new ModelSpec(V04_FILE, 55_658_330L, 48_000_000L),
      new ModelSpec(V06_FILE, 58_017_626L, 50_000_000L),
      new ModelSpec(V11_FILE, 58_017_626L, 50_000_000L),
  };

  private static final class VoiceProfile {
    final String synthFile;
    final int outSr;
    final float targetMedianHz;
    final float maxPitchRatio;
    VoiceProfile(String synthFile, int outSr, float targetMedianHz, float maxPitchRatio) {
      this.synthFile = synthFile;
      this.outSr = outSr;
      this.targetMedianHz = targetMedianHz;
      this.maxPitchRatio = maxPitchRatio;
    }
  }

  private static VoiceProfile profileForMode(int mode) {
    switch (mode) {
      case 1:  return new VoiceProfile(V01_FILE, 40000, 208.0f, 2.55f); // Soft Female
      case 2:  return new VoiceProfile(V02_FILE, 40000, 175.0f, 2.40f); // Velvet Female
      case 3:  return new VoiceProfile(V03_FILE, 40000, 128.0f, 2.00f); // Soft Male
      case 4:  return new VoiceProfile(V04_FILE, 40000,  92.0f, 1.60f); // Deep Male
      case 5:  return new VoiceProfile(V03_FILE, 40000, 118.0f, 1.90f); // Robotic (+ vocoder FX)
      case 6:  return new VoiceProfile(V06_FILE, 48000, 265.0f, 2.85f); // Child
      case 7:  return new VoiceProfile(V04_FILE, 40000, 110.0f, 1.75f); // Studio Radio (+ FM FX)
      case 8:  return new VoiceProfile(V06_FILE, 48000, 315.0f, 3.15f); // Mickey Mouse (+ cartoon EQ)
      case 9:  return new VoiceProfile(V04_FILE, 40000,  72.0f, 1.40f); // Demon (+ growl/cavern FX)
      case 10: return new VoiceProfile(V04_FILE, 40000, 116.0f, 1.80f); // Walkie-Talkie (+ radio FX)
      case 11: return new VoiceProfile(V11_FILE, 48000, 255.0f, 2.85f); // Anime
      case 12: return new VoiceProfile(V04_FILE, 40000,  98.0f, 1.65f); // Armor Pierced (+ tank FX)
      default: return new VoiceProfile(V01_FILE, 40000, 208.0f, 2.55f);
    }
  }

  private static final int INPUT_SR = 16000;
  private static final int CHUNK_SAMPLES = INPUT_SR * 6;         // 6.0s chunks for long messages
  private static final int MAX_SINGLE_SAMPLES = INPUT_SR * 8;    // 8.0s single pass
  private static final int OVERLAP_SAMPLES = (INPUT_SR * 3) / 10; // 300ms cosine overlap-add
  private static final int FEAT_DIM = 768;

  private static final double F0_MIN = 50.0;
  private static final double F0_MAX = 1100.0;
  private static final double F0_MEL_MIN = 1127.0 * Math.log(1.0 + F0_MIN / 700.0);
  private static final double F0_MEL_MAX = 1127.0 * Math.log(1.0 + F0_MAX / 700.0);

  private static final Object ORT_LOCK = new Object();
  private static OrtEnvironment ortEnv = null;
  private static OrtSession cvSession = null;
  private static OrtSession fcpeSession = null;
  private static OrtSession synthSession = null;
  private static String loadedSynthFile = null;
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

    long totalEst = 0L;
    for (ModelSpec ms : ALL_MODELS) totalEst += ms.approxBytes;
    final long totalFinalEst = totalEst;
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

        long doneBefore = 0L;
        for (int i = 0; i < ALL_MODELS.length; i++) {
          if (cancelled[0]) break;
          ModelSpec ms = ALL_MODELS[i];
          File dst = new File(dir, ms.file);
          if (dst.exists() && dst.length() >= ms.minBytes) {
            doneBefore += dst.length();
            int pct = (int) Math.min(99L, (doneBefore * 100L) / Math.max(1L, totalFinalEst));
            DrgVoiceProgress.update(pct, String.format("%d/%d • %.0f / %.0f MB", i + 1, ALL_MODELS.length, doneBefore / 1048576f, totalFinalEst / 1048576f));
            continue;
          }
          boolean oneOk = downloadOne(ms, dst, doneBefore, totalFinalEst, i + 1, ALL_MODELS.length, cancelled);
          if (!oneOk) {
            throw new RuntimeException("Failed downloading " + ms.file);
          }
          doneBefore += dst.length();
        }

        if (!cancelled[0]) {
          try (FileOutputStream fos = new FileOutputStream(new File(dir, READY_FILE))) {
            fos.write("rvc2_studio_w16_ok".getBytes("UTF-8"));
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

  // ===== ORT SESSION MANAGEMENT (LOW-RAM SINGLE-SYNTH CACHE) =====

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

  private static void closeAllSessionsLocked() {
    if (cvSession != null) {
      try { cvSession.close(); } catch (Throwable ignored) {}
      cvSession = null;
    }
    if (fcpeSession != null) {
      try { fcpeSession.close(); } catch (Throwable ignored) {}
      fcpeSession = null;
    }
    closeSynthLocked();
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

    prepareCleanInput(audio16);
    float[] frameEnv = applyInputSilenceGate(audio16);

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

      // Stage 1: Run ContentVec-768 + FCPE neural F0 across all chunks to compute global median pitch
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
          if (hz > 45.0f && hz < 600.0f) allVoicedF0.add(hz);
        }
      }

      // Compute speaker's true global median F0 so pitch ratio is rock-solid & natural
      float medF0 = 120.0f;
      if (allVoicedF0.size() >= 6) {
        float[] vals = new float[allVoicedF0.size()];
        for (int i = 0; i < vals.length; i++) vals[i] = allVoicedF0.get(i);
        Arrays.sort(vals);
        medF0 = vals[vals.length / 2];
      }
      float pitchRatio = prof.targetMedianHz / Math.max(60.0f, medF0);
      if (pitchRatio < 0.32f) pitchRatio = 0.32f;
      if (pitchRatio > prof.maxPitchRatio) pitchRatio = prof.maxPitchRatio;

      // Stage 2: Load target voice studio NSF-HiFiGAN session (40 kHz or 48 kHz)
      DrgVoiceProgress.update(38, 46, DrgLang.get("vai_stage_prep"));
      ensureSynthLocked(prof.synthFile);
      if (cancelFlag != null && cancelFlag.get()) return null;

      int hopOut = prof.outSr / 100; // 400 @ 40kHz, 480 @ 48kHz
      if (totalChunks == 1) {
        String timeSub = String.format("%.1f / %.1f s", totalSec, totalSec);
        DrgVoiceProgress.update(46, 89, timeSub);
        float[] wav = runSynthLocked(chunkFeats.get(0), chunkT50.get(0), chunkF0.get(0), pitchRatio);
        if (cancelFlag != null && cancelFlag.get()) return null;
        if (wav == null || wav.length < 1000) return null;
        applySoftOutputGate(wav, frameEnv, hopOut);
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

          float[] wav = runSynthLocked(chunkFeats.get(i), chunkT50.get(i), chunkF0.get(i), pitchRatio);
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
        applySoftOutputGate(finalOut, frameEnv, hopOut);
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

  private static float[] runSynthLocked(float[] flatFeats50, int frames50, float[] f0Raw, float pitchRatio) throws Exception {
    int frames100 = frames50 * 2;
    int T = Math.min(frames100, f0Raw.length);
    if (T < 12) return null;

    // 2x nearest upsample (50 Hz -> 100 Hz)
    float[] feats100 = new float[T * FEAT_DIM];
    for (int t = 0; t < T; t++) {
      int srcF = t >> 1;
      System.arraycopy(flatFeats50, srcF * FEAT_DIM, feats100, t * FEAT_DIM, FEAT_DIM);
    }

    // Shift F0 smoothly + compute RVC mel-coarse quantization (1..255)
    float[] pitchf = new float[T];
    long[] pitch = new long[T];
    double melSpan = F0_MEL_MAX - F0_MEL_MIN;
    for (int t = 0; t < T; t++) {
      float hz = f0Raw[t];
      if (hz > 0.0f) {
        float shifted = hz * pitchRatio;
        if (shifted > 1050.0f) shifted = 1050.0f;
        pitchf[t] = shifted;
        double mel = 1127.0 * Math.log(1.0 + shifted / 700.0);
        double q = (mel - F0_MEL_MIN) * 254.0 / melSpan + 1.0;
        long qi = Math.round(q);
        if (qi < 1L) qi = 1L;
        else if (qi > 255L) qi = 255L;
        pitch[t] = qi;
      } else {
        pitchf[t] = 0.0f;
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

  // ===== AUDIO CONDITIONING, SILENCE GATE & ANTI-ALIASED CUBIC RESAMPLING =====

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
    float gain = (peak > 0.005f && peak < 0.16f) ? Math.min(3.5f, 0.36f / peak) : 1.0f;
    for (int i = 0; i < x.length; i++) {
      float v = (x[i] - dc) * gain;
      if (v > 0.99f) v = 0.99f;
      else if (v < -0.99f) v = -0.99f;
      x[i] = v;
    }
  }

  /**
   * Smooth 10ms RMS silence gate on 16 kHz input: eliminates breath/room hiss during pauses
   * so the neural vocoder never hallucinates breathing noise between words.
   * Returns per-10ms-frame smoothed gate gain [0..1] for matching output pause attenuation.
   */
  private static float[] applyInputSilenceGate(float[] x) {
    int hop = INPUT_SR / 100; // 160 samples = 10ms
    int nFrames = (x.length + hop - 1) / hop;
    float[] rms = new float[nFrames];
    float maxRms = 0.01f;
    for (int f = 0; f < nFrames; f++) {
      int st = f * hop;
      int en = Math.min(x.length, st + hop);
      double sumSq = 0.0;
      for (int i = st; i < en; i++) sumSq += x[i] * x[i];
      float r = (float) Math.sqrt(sumSq / Math.max(1, en - st));
      rms[f] = r;
      if (r > maxRms) maxRms = r;
    }
    // Adaptive threshold based on recording loudness (never gates quiet speech)
    float openThr = Math.max(0.012f, Math.min(0.025f, maxRms * 0.075f));
    float closeThr = openThr * 0.45f;
    float[] gate = new float[nFrames];
    float env = 0.0f;
    for (int f = 0; f < nFrames; f++) {
      float r = rms[f];
      float target;
      if (r >= openThr) target = 1.0f;
      else if (r <= closeThr) target = 0.02f;
      else target = 0.02f + 0.98f * ((r - closeThr) / (openThr - closeThr));
      // Fast attack (preserve consonant onsets like P/T/K/S), gentle release (natural word tails)
      float coeff = (target > env) ? 0.65f : 0.22f;
      env = env + coeff * (target - env);
      gate[f] = env;
    }
    // Slight lookahead (1 frame = 10ms) so plosives are never clipped
    for (int f = 0; f < nFrames; f++) {
      float g = (f + 1 < nFrames) ? Math.max(gate[f], gate[f + 1]) : gate[f];
      int st = f * hop;
      int en = Math.min(x.length, st + hop);
      for (int i = st; i < en; i++) x[i] *= g;
    }
    return gate;
  }

  private static void applySoftOutputGate(float[] wav, float[] frameEnv, int hopOut) {
    if (wav == null || frameEnv == null || frameEnv.length == 0 || hopOut <= 0) return;
    int nFrames = frameEnv.length;
    for (int f = 0; f < nFrames; f++) {
      float g = frameEnv[f];
      if (f > 0 && frameEnv[f - 1] > g) g = Math.max(g, frameEnv[f - 1] * 0.85f);
      if (f + 1 < nFrames && frameEnv[f + 1] > g) g = Math.max(g, frameEnv[f + 1]);
      float outG = 0.06f + 0.94f * g;
      int st = f * hopOut;
      if (st >= wav.length) break;
      int en = Math.min(wav.length, st + hopOut);
      for (int i = st; i < en; i++) wav[i] *= outG;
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
