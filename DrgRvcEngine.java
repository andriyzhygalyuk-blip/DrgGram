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
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;

/**
 * Full offline RVC v2 ONNX voice conversion engine for DrgGram.
 * Downloads ContentVec-768 (q8), RMVPE (q8), and 6 RVC v2 voice synthesizers ONCE (~823 MB total),
 * then converts voice messages and video notes of any length (up to 10 min) in RAM-safe chunks
 * with live updates to the neon blurred progress card (DrgVoiceProgress).
 */
public class DrgRvcEngine {
  private static final String DIR_NAME = "drg_voice_rvc_v2";
  private static final String READY_FILE = "ready_rvc_v2_768.ok";

  private static final String BASE_CV_URL =
      "https://huggingface.co/TigreGotico/voiceclonnx-rvc/resolve/main/contentvec_768l12.onnx";
  private static final String BASE_RMVPE_URL =
      "https://huggingface.co/TigreGotico/voiceclonnx-rvc/resolve/main/rmvpe.onnx";
  private static final String VOICE_BASE_URL =
      "https://huggingface.co/ozada/onnx_rvc/resolve/main/";

  private static final class ModelSpec {
    final String file;
    final String url;
    final long approxBytes;
    final long minBytes;
    ModelSpec(String file, String url, long approxBytes, long minBytes) {
      this.file = file;
      this.url = url;
      this.approxBytes = approxBytes;
      this.minBytes = minBytes;
    }
  }

  // ALL 5 voice models verified 768-dim RVC v2 (drake.onnx and woman_4.onnx were v1 256-dim and caused ORT_INVALID_ARGUMENT!)
  private static final ModelSpec[] ALL_MODELS = {
      new ModelSpec("contentvec_768l12.onnx", BASE_CV_URL,    377_800_000L, 300_000_000L),
      new ModelSpec("rmvpe.onnx",             BASE_RMVPE_URL, 361_600_000L, 280_000_000L),
      new ModelSpec("woman_1.onnx",           VOICE_BASE_URL + "woman_1.onnx",       110_925_800L, 70_000_000L),
      new ModelSpec("woman_2.onnx",           VOICE_BASE_URL + "woman_2.onnx",       110_925_800L, 70_000_000L),
      new ModelSpec("woman_3.onnx",           VOICE_BASE_URL + "woman_3.onnx",       115_600_000L, 70_000_000L),
      new ModelSpec("travisscottv2.onnx",     VOICE_BASE_URL + "travisscottv2.onnx", 110_900_000L, 70_000_000L),
      new ModelSpec("donaldtrump.onnx",       VOICE_BASE_URL + "donaldtrump.onnx",   110_900_000L, 70_000_000L),
  };

  private static final int SR_16K = 16000;
  private static final int N_FFT = 1024;
  private static final int RMVPE_HOP = 160;
  private static final int N_MELS = 128;
  private static final int F0_BINS = 360;
  private static final int CHUNK_16K = SR_16K * 6;     // 6s chunk -> low RAM on all devices
  private static final int OVERLAP_16K = SR_16K / 5;   // 200ms smooth crossfade
  private static final float F0_MIN = 50.0f;
  private static final float F0_MAX = 1100.0f;

  private static final float[] HANN_1024 = new float[N_FFT];
  private static final float[][] MEL_FB = buildSlaneyMelFilterbank(SR_16K, N_FFT, N_MELS, 30.0, 8000.0);

  static {
    for (int i = 0; i < N_FFT; i++) {
      HANN_1024[i] = (float) (0.5 - 0.5 * Math.cos((2.0 * Math.PI * i) / N_FFT));
    }
  }

  private static final Object ORT_LOCK = new Object();
  private static OrtEnvironment ortEnv = null;
  private static OrtSession cvSession = null;
  private static OrtSession rmvpeSession = null;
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
        String.format("0.0 / %.0f MB", totalFinalEst / 1048576f),
        () -> cancelled[0] = true
    );

    new Thread(() -> {
      boolean ok = false;
      try {
        File dir = modelDir(ctx);
        if (!dir.exists()) dir.mkdirs();
        // Clean up legacy q8 and incompatible v1 (256-dim) models
        try { new File(dir, "contentvec_768l12_q8.onnx").delete(); } catch (Throwable ignored) {}
        try { new File(dir, "rmvpe_q8.onnx").delete(); } catch (Throwable ignored) {}
        try { new File(dir, "drake.onnx").delete(); } catch (Throwable ignored) {}
        try { new File(dir, "woman_4.onnx").delete(); } catch (Throwable ignored) {}
        try { new File(dir, "ready_rvc_v2.ok").delete(); } catch (Throwable ignored) {}
        try { new File(dir, "ready_rvc_v2_fp32.ok").delete(); } catch (Throwable ignored) {}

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
            fos.write("rvc_v2_ok".getBytes("UTF-8"));
          }
          ok = isInstalled(ctx);
        }
      } catch (Throwable t) {
        FileLog.e("DrgRvcEngine: download failed", t);
        ok = false;
      } finally {
        downloading = false;
      }

      final boolean finalOk = ok;
      DrgVoiceProgress.dismiss();
      DrgPluginManager.H.post(() -> {
        if (cancelled[0]) return;
        if (finalOk) {
          Toast.makeText(ApplicationLoader.applicationContext, DrgLang.get("vai_ready"), Toast.LENGTH_LONG).show();
          if (onReady != null) onReady.run();
        } else {
          Toast.makeText(ApplicationLoader.applicationContext, DrgLang.get("vai_err"), Toast.LENGTH_LONG).show();
        }
      });
    }, "DrgRvcDownload").start();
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
        byte[] buf = new byte[32768];
        int n;
        while ((n = is.read(buf)) > 0) {
          if (cancelled[0]) {
            part.delete();
            return false;
          }
          os.write(buf, 0, n);
          curBytes += n;
          long now = SystemClock.uptimeMillis();
          if (now - lastUiMs >= 120L) {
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

  private static String voiceFileForMode(int mode) {
    switch (mode) {
      case 1:  return "woman_1.onnx";       // Soft Female (768-dim v2)
      case 2:  return "woman_2.onnx";       // Velvet Female (768-dim v2)
      case 3:  return "travisscottv2.onnx"; // Soft Male (768-dim v2)
      case 4:  return "donaldtrump.onnx";   // Deep Male (768-dim v2)
      case 5:  return "travisscottv2.onnx"; // Robotic (+ vocoder/comb FX)
      case 6:  return "woman_3.onnx";       // Child (768-dim v2)
      case 7:  return "donaldtrump.onnx";   // Studio Radio (+ FM broadcaster EQ)
      case 8:  return "woman_3.onnx";       // Mickey Mouse (+ cartoon upward shift)
      case 9:  return "donaldtrump.onnx";   // Demon (+ deep shift + echo)
      case 10: return "travisscottv2.onnx"; // Walkie-Talkie (+ bandpass + static)
      case 11: return "woman_3.onnx";       // Anime (+ light anime lift)
      case 12: return "donaldtrump.onnx";   // Armor Pierced (+ tank intercom)
      default: return "woman_1.onnx";
    }
  }

  // Natural F0 shift ratio preventing chipmunk effect on short voice clips!
  private static float computeSafePitchRatio(int mode, float medF0) {
    if (medF0 < 55f) return 1.0f;
    boolean isAlreadyFemale = medF0 >= 165f;
    float target;
    float minR, maxR;
    switch (mode) {
      case 1:  // Soft Female (natural warm adult woman ~185 Hz, NOT 280 Hz chipmunk!)
        if (isAlreadyFemale) return 1.0f;
        target = 185f; minR = 1.28f; maxR = 1.66f; break;
      case 2:  // Velvet Female (warm adult alto ~170 Hz)
        if (isAlreadyFemale) return 1.0f;
        target = 170f; minR = 1.20f; maxR = 1.54f; break;
      case 3:  // Soft Male
        target = 118f; minR = 0.85f; maxR = 1.08f; break;
      case 4:  // Deep Male
        target = 92f;  minR = 0.65f; maxR = 0.90f; break;
      case 5:  // Robotic
        target = 116f; minR = 0.85f; maxR = 1.08f; break;
      case 6:  // Child
        target = 232f; minR = 1.45f; maxR = 1.92f; break;
      case 7:  // Studio Radio
        target = 108f; minR = 0.78f; maxR = 1.02f; break;
      case 8:  // Mickey Mouse
        target = 280f; minR = 1.72f; maxR = 2.15f; break;
      case 9:  // Demon
        target = 74f;  minR = 0.56f; maxR = 0.80f; break;
      case 10: // Walkie-Talkie
        target = 122f; minR = 0.88f; maxR = 1.12f; break;
      case 11: // Anime
        target = 212f; minR = 1.38f; maxR = 1.80f; break;
      case 12: // Armor Pierced
        target = 98f;  minR = 0.70f; maxR = 0.95f; break;
      default:
        return 1.0f;
    }
    return Math.max(minR, Math.min(maxR, target / medF0));
  }

  private static void closeAllSessionsLocked() {
    if (cvSession != null) { try { cvSession.close(); } catch (Throwable ignored) {} cvSession = null; }
    if (rmvpeSession != null) { try { rmvpeSession.close(); } catch (Throwable ignored) {} rmvpeSession = null; }
    if (synthSession != null) { try { synthSession.close(); } catch (Throwable ignored) {} synthSession = null; loadedSynthFile = null; }
  }

  private static void ensureSessionsLocked(String synthFile) throws Exception {
    Context app = ApplicationLoader.applicationContext;
    File dir = modelDir(app);
    if (ortEnv == null) ortEnv = OrtEnvironment.getEnvironment();

    OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
    opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
    int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
    opts.setIntraOpNumThreads(threads);

    if (cvSession == null) {
      try {
        cvSession = ortEnv.createSession(new File(dir, "contentvec_768l12.onnx").getAbsolutePath(), opts);
      } catch (Throwable t) {
        throw new RuntimeException("[cv_load] " + t.getMessage(), t);
      }
    }
    if (rmvpeSession == null) {
      try {
        rmvpeSession = ortEnv.createSession(new File(dir, "rmvpe.onnx").getAbsolutePath(), opts);
      } catch (Throwable t) {
        throw new RuntimeException("[rmvpe_load] " + t.getMessage(), t);
      }
    }
    if (synthSession == null || !synthFile.equals(loadedSynthFile)) {
      if (synthSession != null) {
        try { synthSession.close(); } catch (Throwable ignored) {}
        synthSession = null;
      }
      try {
        synthSession = ortEnv.createSession(new File(dir, synthFile).getAbsolutePath(), opts);
      } catch (Throwable t) {
        throw new RuntimeException("[synth_load:" + synthFile + "] " + t.getMessage(), t);
      }
      loadedSynthFile = synthFile;
    }
    lastOrtUseMs = SystemClock.uptimeMillis();
    DrgPluginManager.H.removeCallbacks(idleCloser);
    DrgPluginManager.H.postDelayed(idleCloser, 90_000L);
  }

  public static final class ConvertedAudio {
    public final float[] samples;
    public final int sampleRate;
    ConvertedAudio(float[] samples, int sampleRate) {
      this.samples = samples;
      this.sampleRate = sampleRate;
    }
  }

  public static ConvertedAudio convert(short[] inPcm, int inSr, int mode, java.util.concurrent.atomic.AtomicBoolean cancelFlag) throws Exception {
    float[] audio16 = resampleShortToFloat(inPcm, inSr, SR_16K);
    if (audio16.length < 3200) return null;

    String synthFile = voiceFileForMode(mode);
    float totalSec = audio16.length / (float) SR_16K;

    int estOutSr = 40000;
    float[] outAccum = null;
    float[] weightAccum = null;
    int detectedSr = 0;

    int step = CHUNK_16K - OVERLAP_16K;
    Random rng = new Random(12345L);

    synchronized (ORT_LOCK) {
      ensureSessionsLocked(synthFile);

      for (int start = 0; start < audio16.length; start += step) {
        if (cancelFlag != null && cancelFlag.get()) return null;
        int end = Math.min(audio16.length, start + CHUNK_16K);
        int len = end - start;
        if (len < 1600) break;

        int startPct = 10 + (int) ((start * 76L) / Math.max(1, audio16.length));
        DrgVoiceProgress.update(startPct, String.format("%.1f / %.1f s", start / (float) SR_16K, totalSec));

        float[] chunk = Arrays.copyOfRange(audio16, start, end);
        float[] conv = convertSingleChunkLocked(chunk, mode, rng);
        if (conv == null || conv.length == 0) continue;

        if (detectedSr <= 0) {
          float ratio = conv.length / (float) chunk.length;
          if (ratio > 2.75f) detectedSr = 48000;
          else if (ratio > 2.25f) detectedSr = 40000;
          else detectedSr = 32000;
          estOutSr = detectedSr;
          int totalOutLen = (int) Math.ceil((double) audio16.length * estOutSr / SR_16K) + 1024;
          outAccum = new float[totalOutLen];
          weightAccum = new float[totalOutLen];
        }

        int outStart = (int) Math.round((double) start * estOutSr / SR_16K);
        int copyLen = Math.min(conv.length, outAccum.length - outStart);
        int fade = Math.min((int) (OVERLAP_16K * (double) estOutSr / SR_16K), copyLen / 4);
        for (int i = 0; i < copyLen; i++) {
          float w = 1.0f;
          if (start > 0 && i < fade) {
            w = (float) (0.5 - 0.5 * Math.cos(Math.PI * i / fade));
          } else if (end < audio16.length && i >= copyLen - fade) {
            int rem = copyLen - 1 - i;
            w = (float) (0.5 - 0.5 * Math.cos(Math.PI * rem / fade));
          }
          outAccum[outStart + i] += conv[i] * w;
          weightAccum[outStart + i] += w;
        }

        int donePct = 10 + (int) ((end * 76L) / Math.max(1, audio16.length));
        DrgVoiceProgress.update(Math.min(86, donePct), String.format("%.1f / %.1f s", end / (float) SR_16K, totalSec));
        if (end >= audio16.length) break;
      }
    }

    if (outAccum == null || detectedSr <= 0) return null;
    int finalLen = Math.min(outAccum.length, (int) Math.round((double) audio16.length * detectedSr / SR_16K));
    float[] result = new float[Math.max(1, finalLen)];
    for (int i = 0; i < result.length; i++) {
      result[i] = weightAccum[i] > 1e-4f ? (outAccum[i] / weightAccum[i]) : outAccum[i];
    }
    return new ConvertedAudio(result, detectedSr);
  }

  private static float[] convertSingleChunkLocked(float[] chunk16, int mode, Random rng) throws Exception {
    // 1. ContentVec-768 -> [1, T_feat, 768] @ 50fps
    float[] cvFlat;
    try {
      cvFlat = runContentVec(chunk16);
    } catch (Throwable t) {
      throw new RuntimeException("[cv_run] " + t.getMessage(), t);
    }
    if (cvFlat == null) return null;
    int featFrames = cvFlat.length / 768;
    if (featFrames < 2) return null;

    // 2. Upsample 2x nearest-neighbor -> 100fps ([1, T_2, 768]) matching RVC v2 hop=160 @ 16kHz
    int t2 = featFrames * 2;

    // 3. RMVPE F0 extraction @ 100fps
    float[] f0;
    try {
      f0 = runRmvpe(chunk16, t2);
    } catch (Throwable t) {
      throw new RuntimeException("[rmvpe_run] " + t.getMessage(), t);
    }
    int pLen = Math.min(t2, f0.length);
    if (pLen < 4) return null;

    // Auto-shift F0 smoothly toward natural target register (never chipmunk!)
    float med = computeVoicedMedian(f0, pLen);
    float ratio = computeSafePitchRatio(mode, med);
    if (Math.abs(ratio - 1.0f) > 0.01f) {
      for (int i = 0; i < pLen; i++) {
        if (f0[i] > 0f) {
          f0[i] = Math.max(F0_MIN, Math.min(F0_MAX, f0[i] * ratio));
        }
      }
    }

    // Build phone [1, pLen, 768]
    float[] phone = new float[pLen * 768];
    for (int t = 0; t < pLen; t++) {
      int srcT = Math.min(featFrames - 1, t / 2);
      System.arraycopy(cvFlat, srcT * 768, phone, t * 768, 768);
    }

    // Build pitch (mel quantized 1..255) and pitchf (Hz)
    long[] pitch = new long[pLen];
    float[] pitchf = new float[pLen];
    double f0MelMin = 1127.0 * Math.log(1.0 + F0_MIN / 700.0);
    double f0MelMax = 1127.0 * Math.log(1.0 + F0_MAX / 700.0);
    for (int t = 0; t < pLen; t++) {
      float hz = f0[t];
      pitchf[t] = hz;
      if (hz <= 0f) {
        pitch[t] = 1L;
      } else {
        double mel = 1127.0 * Math.log(1.0 + hz / 700.0);
        int q = (int) Math.round((mel - f0MelMin) * 254.0 / (f0MelMax - f0MelMin) + 1.0);
        pitch[t] = Math.max(1, Math.min(255, q));
      }
    }

    // Build rnd [1, 192, pLen]
    float[] rnd = new float[192 * pLen];
    for (int i = 0; i < rnd.length; i++) {
      rnd[i] = (float) rng.nextGaussian();
    }

    // 4. Run RVC v2 Synthesizer (ozada/onnx_rvc)
    Map<String, OnnxTensor> inputs = new HashMap<>();
    try (OnnxTensor tPhone = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(phone), new long[]{1, pLen, 768});
         OnnxTensor tLen   = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(new long[]{pLen}), new long[]{1});
         OnnxTensor tPitch = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(pitch), new long[]{1, pLen});
         OnnxTensor tPitchF= OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(pitchf), new long[]{1, pLen});
         OnnxTensor tDs    = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(new long[]{0L}), new long[]{1});
         OnnxTensor tRnd   = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(rnd), new long[]{1, 192, pLen})) {
      Set<String> names = synthSession.getInputNames();
      inputs.put(names.contains("phone") ? "phone" : findKey(names, "phone"), tPhone);
      inputs.put(names.contains("phone_lengths") ? "phone_lengths" : findKey(names, "len"), tLen);
      inputs.put(names.contains("pitch") ? "pitch" : findKey(names, "pitch"), tPitch);
      inputs.put(names.contains("pitchf") ? "pitchf" : findKey(names, "pitchf"), tPitchF);
      if (names.contains("ds")) inputs.put("ds", tDs);
      else if (names.contains("sid")) inputs.put("sid", tDs);
      if (names.contains("rnd")) inputs.put("rnd", tRnd);

      try (OrtSession.Result res = synthSession.run(inputs)) {
        Object val = res.get(0).getValue();
        if (val instanceof float[][][]) return ((float[][][]) val)[0][0];
        if (val instanceof float[][]) return ((float[][]) val)[0];
        if (val instanceof float[]) return (float[]) val;
      } catch (Throwable t) {
        throw new RuntimeException("[synth_run] " + t.getMessage(), t);
      }
    }
    return null;
  }

  private static float[] runContentVec(float[] audio16) throws Exception {
    Map<String, NodeInfo> infoMap = cvSession.getInputInfo();
    String audioName = null;
    long[] audioShape = new long[]{1, audio16.length};
    Map<String, OnnxTensor> ins = new HashMap<>();
    List<OnnxTensor> toClose = new ArrayList<>();
    try {
      for (Map.Entry<String, NodeInfo> e : infoMap.entrySet()) {
        String name = e.getKey();
        NodeInfo ni = e.getValue();
        TensorInfo ti = (ni != null && ni.getInfo() instanceof TensorInfo) ? (TensorInfo) ni.getInfo() : null;
        if (audioName == null || name.toLowerCase().contains("input") || name.toLowerCase().contains("source") || name.toLowerCase().contains("wave")) {
          if (audioName == null) {
            audioName = name;
            if (ti != null && ti.getShape() != null && ti.getShape().length == 3) {
              audioShape = new long[]{1, 1, audio16.length};
            }
            OnnxTensor t = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(audio16), audioShape);
            toClose.add(t);
            ins.put(name, t);
            continue;
          }
        }
        // Optional mask/padding tensor
        if (name.toLowerCase().contains("mask")) {
          if (ti != null && ti.type == ai.onnxruntime.OnnxJavaType.BOOL) {
            boolean[] m = new boolean[audio16.length];
            Arrays.fill(m, name.toLowerCase().contains("attention"));
            OnnxTensor mt = OnnxTensor.createTensor(ortEnv, new boolean[][]{m});
            toClose.add(mt);
            ins.put(name, mt);
          } else {
            long[] m = new long[audio16.length];
            if (name.toLowerCase().contains("attention")) Arrays.fill(m, 1L);
            OnnxTensor mt = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(m), new long[]{1, audio16.length});
            toClose.add(mt);
            ins.put(name, mt);
          }
        }
      }
      try (OrtSession.Result res = cvSession.run(ins)) {
        OnnxValue ov = res.get(0);
        Object val = ov.getValue();
        if (val instanceof float[][][]) {
          float[][][] m = (float[][][]) val;
          int a = m[0].length;
          int b = m[0][0].length;
          if (b == 768) {
            float[] flat = new float[a * 768];
            for (int i = 0; i < a; i++) System.arraycopy(m[0][i], 0, flat, i * 768, 768);
            return flat;
          } else if (a == 768) {
            float[] flat = new float[b * 768];
            for (int t = 0; t < b; t++) {
              for (int c = 0; c < 768; c++) flat[t * 768 + c] = m[0][c][t];
            }
            return flat;
          } else {
            int d = Math.min(768, b);
            float[] flat = new float[a * 768];
            for (int i = 0; i < a; i++) System.arraycopy(m[0][i], 0, flat, i * 768, d);
            return flat;
          }
        }
      }
    } finally {
      for (OnnxTensor t : toClose) {
        try { t.close(); } catch (Throwable ignored) {}
      }
    }
    return null;
  }

  private static float[] runRmvpe(float[] audio16, int targetFrames) throws Exception {
    // Compute 128-bin log-mel spectrogram [1, 128, nPad] where nPad is multiple of 32
    int rawFrames = Math.max(1, audio16.length / RMVPE_HOP + 1);
    int nPad = ((rawFrames + 31) / 32) * 32;
    float[] mel = new float[N_MELS * nPad];
    Arrays.fill(mel, (float) Math.log(1e-5));

    float[] re = new float[N_FFT];
    float[] im = new float[N_FFT];
    int halfPad = N_FFT / 2;
    for (int t = 0; t < rawFrames; t++) {
      int center = t * RMVPE_HOP;
      for (int i = 0; i < N_FFT; i++) {
        int idx = center - halfPad + i;
        if (idx < 0) idx = -idx;
        if (idx >= audio16.length) idx = Math.max(0, 2 * audio16.length - 2 - idx);
        re[i] = audio16[idx] * HANN_1024[i];
        im[i] = 0f;
      }
      fft1024(re, im);
      float[] mag = new float[513];
      for (int k = 0; k < 513; k++) {
        mag[k] = (float) Math.sqrt(re[k] * re[k] + im[k] * im[k]);
      }
      for (int m = 0; m < N_MELS; m++) {
        float sum = 0f;
        float[] fb = MEL_FB[m];
        for (int k = 0; k < 513; k++) {
          if (fb[k] > 0f) sum += fb[k] * mag[k];
        }
        mel[m * nPad + t] = (float) Math.log(Math.max(1e-5f, sum));
      }
    }

    Map<String, NodeInfo> infoMap = rmvpeSession.getInputInfo();
    String inName = infoMap.keySet().iterator().next();
    // Some exports expect [1, 128, T], others [1, T, 128]
    boolean timeFirst = false;
    NodeInfo ni = infoMap.get(inName);
    if (ni != null && ni.getInfo() instanceof TensorInfo) {
      long[] exp = ((TensorInfo) ni.getInfo()).getShape();
      if (exp != null && exp.length == 3 && exp[2] == N_MELS) {
        timeFirst = true;
      }
    }

    float[] inData = mel;
    long[] inShape = new long[]{1, N_MELS, nPad};
    if (timeFirst) {
      inData = new float[nPad * N_MELS];
      for (int t = 0; t < nPad; t++) {
        for (int m = 0; m < N_MELS; m++) {
          inData[t * N_MELS + m] = mel[m * nPad + t];
        }
      }
      inShape = new long[]{1, nPad, N_MELS};
    }

    float[] f0 = new float[targetFrames];
    try (OnnxTensor inT = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(inData), inShape)) {
      Map<String, OnnxTensor> ins = Collections.singletonMap(inName, inT);
      try (OrtSession.Result res = rmvpeSession.run(ins)) {
        Object val = res.get(0).getValue();
        if (val instanceof float[][][]) {
          float[][] sal = ((float[][][]) val)[0]; // [T_pad, 360]
          int useT = Math.min(targetFrames, sal.length);
          for (int t = 0; t < useT; t++) {
            float[] row = sal[t];
            int best = 0;
            float maxV = -1f;
            for (int c = 0; c < Math.min(F0_BINS, row.length); c++) {
              if (row[c] > maxV) { maxV = row[c]; best = c; }
            }
            if (maxV <= 0.03f) {
              f0[t] = 0f;
            } else {
              double num = 0.0, den = 0.0;
              int lo = Math.max(0, best - 4);
              int hi = Math.min(F0_BINS - 1, best + 4);
              for (int c = lo; c <= hi; c++) {
                float w = row[c];
                double cents = 1997.3794084376191 + 20.0 * c;
                num += w * cents;
                den += w;
              }
              double centsAvg = den > 1e-6 ? num / den : (1997.3794084376191 + 20.0 * best);
              float hz = (float) (10.0 * Math.pow(2.0, centsAvg / 1200.0));
              f0[t] = (hz >= F0_MIN && hz <= F0_MAX) ? hz : 0f;
            }
          }
        }
      }
    }
    return f0;
  }

  private static float computeVoicedMedian(float[] f0, int len) {
    List<Float> voiced = new ArrayList<>();
    for (int i = 0; i < len; i++) {
      if (f0[i] >= F0_MIN && f0[i] <= F0_MAX) voiced.add(f0[i]);
    }
    if (voiced.size() < 3) return 0f;
    Collections.sort(voiced);
    return voiced.get(voiced.size() / 2);
  }

  private static String findKey(Set<String> keys, String sub) {
    for (String k : keys) {
      if (k.toLowerCase().contains(sub)) return k;
    }
    return keys.iterator().next();
  }

  private static float[][] buildSlaneyMelFilterbank(int sr, int nFft, int nMels, double fMin, double fMax) {
    int nBins = nFft / 2 + 1;
    double melMin = hzToMel(fMin);
    double melMax = hzToMel(fMax);
    double[] melPts = new double[nMels + 2];
    for (int i = 0; i < melPts.length; i++) {
      melPts[i] = melMin + (melMax - melMin) * i / (nMels + 1);
    }
    double[] hzPts = new double[melPts.length];
    for (int i = 0; i < hzPts.length; i++) hzPts[i] = melToHz(melPts[i]);

    float[][] fb = new float[nMels][nBins];
    for (int m = 0; m < nMels; m++) {
      double f0 = hzPts[m], f1 = hzPts[m + 1], f2 = hzPts[m + 2];
      for (int k = 0; k < nBins; k++) {
        double f = (double) k * sr / nFft;
        if (f >= f0 && f <= f1 && f1 > f0) {
          fb[m][k] = (float) ((f - f0) / (f1 - f0));
        } else if (f > f1 && f <= f2 && f2 > f1) {
          fb[m][k] = (float) ((f2 - f) / (f2 - f1));
        }
      }
      // Slaney area normalization
      double norm = 2.0 / Math.max(1e-6, f2 - f0);
      for (int k = 0; k < nBins; k++) fb[m][k] *= (float) norm;
    }
    return fb;
  }

  private static double hzToMel(double hz) {
    return 2595.0 * Math.log10(1.0 + hz / 700.0);
  }

  private static double melToHz(double mel) {
    return 700.0 * (Math.pow(10.0, mel / 2595.0) - 1.0);
  }

  private static float[] resampleShortToFloat(short[] in, int inSr, int outSr) {
    float[] f = new float[in.length];
    for (int i = 0; i < in.length; i++) f[i] = in[i] / 32768.0f;
    if (inSr == outSr) return f;
    int outLen = Math.max(1, (int) Math.round((double) in.length * outSr / inSr));
    float[] out = new float[outLen];
    double ratio = (double) inSr / outSr;
    int n = f.length;
    for (int i = 0; i < outLen; i++) {
      double pos = i * ratio;
      int i1 = (int) Math.floor(pos);
      float t = (float) (pos - i1);
      float p0 = f[Math.max(0, Math.min(n - 1, i1 - 1))];
      float p1 = f[Math.max(0, Math.min(n - 1, i1))];
      float p2 = f[Math.max(0, Math.min(n - 1, i1 + 1))];
      float p3 = f[Math.max(0, Math.min(n - 1, i1 + 2))];
      float a = -0.5f * p0 + 1.5f * p1 - 1.5f * p2 + 0.5f * p3;
      float b = p0 - 2.5f * p1 + 2.0f * p2 - 0.5f * p3;
      float c = -0.5f * p0 + 0.5f * p2;
      out[i] = ((a * t + b) * t + c) * t + p1;
    }
    return out;
  }

  private static void fft1024(float[] re, float[] im) {
    int n = 1024;
    int j = 0;
    for (int i = 1; i < n; i++) {
      int bit = n >> 1;
      for (; (j & bit) != 0; bit >>= 1) j ^= bit;
      j ^= bit;
      if (i < j) {
        float tr = re[i]; re[i] = re[j]; re[j] = tr;
        float ti = im[i]; im[i] = im[j]; im[j] = ti;
      }
    }
    for (int len = 2; len <= n; len <<= 1) {
      double ang = -2.0 * Math.PI / len;
      float wLenR = (float) Math.cos(ang);
      float wLenI = (float) Math.sin(ang);
      int half = len >> 1;
      for (int i = 0; i < n; i += len) {
        float wR = 1f, wI = 0f;
        for (int k = 0; k < half; k++) {
          int u = i + k, v = u + half;
          float tR = re[v] * wR - im[v] * wI;
          float tI = re[v] * wI + im[v] * wR;
          re[v] = re[u] - tR;
          im[v] = im[u] - tI;
          re[u] += tR;
          im[u] += tI;
          float nwR = wR * wLenR - wI * wLenI;
          wI = wR * wLenI + wI * wLenR;
          wR = nwR;
        }
      }
    }
  }
}
