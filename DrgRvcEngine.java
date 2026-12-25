package org.telegram.messenger;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.SystemClock;
import android.widget.Toast;
import org.telegram.ui.ActionBar.AlertDialog;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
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
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * 100% Offline Studio 24 kHz Chatterbox VC ONNX engine for DrgGram.
 * - Zero cloud servers, zero quotas, zero internet required after one-time install.
 * - Downloads ONLY 2 INT8-quantized ONNX models ONCE (~466 MB total):
 *     1) speech_encoder_q8.onnx (~215.5 MB)
 *     2) conditional_decoder_q8.onnx (~251.5 MB)
 * - Uses pre-baked speaker prompts bundled in assets/drg_cb_voices.bin (~166 KB)
 *   so zero reference encoding happens on-device.
 * - Adaptive RAM management: on devices with <= 5 GB total RAM (or OOM retry),
 *   closes the encoder session before opening the decoder session to save ~250 MB RAM.
 * - Automatically deletes legacy voice caches (RVC, FACodec, OpenVoice V2) on install.
 */
public class DrgRvcEngine {
  private static final String DIR_NAME = "drg_voice_chatterbox_v1";
  private static final String READY_FILE = "ready_chatterbox_v1.ok";
  private static final String ASSET_VOICES = "drg_cb_voices.bin";
  private static final String BASE_URL =
      "https://huggingface.co/OpenVoiceOS-Model-Exports/chatterbox/resolve/main/onnx/";

  private static final String ENC_FILE = "speech_encoder_q8.onnx";
  private static final String DEC_FILE = "conditional_decoder_q8.onnx";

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

  private static final ModelSpec[] ALL_MODELS = {
      new ModelSpec(ENC_FILE, BASE_URL + ENC_FILE, 225_938_772L, 200_000_000L),
      new ModelSpec(DEC_FILE, BASE_URL + DEC_FILE, 263_723_893L, 220_000_000L),
  };

  private static final int MODEL_SR = 24000;
  private static final int CHUNK_SAMPLES = MODEL_SR * 5;        // 5.0s chunks for fast low-RAM attention
  private static final int MAX_SINGLE_SAMPLES = (MODEL_SR * 13) / 2; // 6.5s max single chunk
  private static final int OVERLAP_SAMPLES = MODEL_SR / 4;      // 250ms cosine overlap-add crossfade
  private static final int X_VEC_DIM = 192;
  private static final int MEL_BINS = 80;

  private static final class VoicePrompt {
    final long[] tokens;
    final float[] xVector;      // [192]
    final float[] speakerFeat;  // [featT * 80]
    final int featT;
    VoicePrompt(long[] tokens, float[] xVector, float[] speakerFeat, int featT) {
      this.tokens = tokens;
      this.xVector = xVector;
      this.speakerFeat = speakerFeat;
      this.featT = featT;
    }
  }

  private static final Object ORT_LOCK = new Object();
  private static OrtEnvironment ortEnv = null;
  private static OrtSession encSession = null;
  private static OrtSession decSession = null;
  private static VoicePrompt[] cachedPrompts = null;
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
        try { deleteDirRecursive(new File(app.getFilesDir(), "drg_voice_rvc_v2")); } catch (Throwable ignored) {}
        try { deleteDirRecursive(new File(app.getFilesDir(), "drg_voice_facodec_v2")); } catch (Throwable ignored) {}
        try { deleteDirRecursive(new File(app.getFilesDir(), "drg_voice_ov2_studio")); } catch (Throwable ignored) {}
        try { deleteDirRecursive(new File(app.getFilesDir(), "drg_voice_meanvc2_v1")); } catch (Throwable ignored) {}
        try { deleteDirRecursive(new File(app.getFilesDir(), "drg_voice_knnvc_v1")); } catch (Throwable ignored) {}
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
            fos.write("chatterbox_q8_ok".getBytes("UTF-8"));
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

  // ===== PRE-BAKED VOICE PROMPT LOADER (assets/drg_cb_voices.bin) =====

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

  private static VoicePrompt getPromptLocked(int mode) throws Exception {
    if (cachedPrompts == null) {
      Context app = ApplicationLoader.applicationContext;
      byte[] raw;
      try (InputStream is = app.getAssets().open(ASSET_VOICES);
           ByteArrayOutputStream bos = new ByteArrayOutputStream(180_000)) {
        byte[] buf = new byte[16384];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        raw = bos.toByteArray();
      } catch (Throwable t) {
        throw new RuntimeException("[cb_asset] " + t.getMessage(), t);
      }

      ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
      if (raw.length < 64 || bb.get() != 'D' || bb.get() != 'C' || bb.get() != 'B' || bb.get() != 'V') {
        throw new RuntimeException("[cb_asset] invalid magic");
      }
      int version = bb.getInt();
      int modeCount = bb.getInt();
      int uniqueCount = bb.getInt();
      if (version != 1 || modeCount < 12 || uniqueCount <= 0) {
        throw new RuntimeException("[cb_asset] invalid header v=" + version);
      }
      int[] modeToIdx = new int[modeCount];
      for (int i = 0; i < modeCount; i++) modeToIdx[i] = bb.getInt();

      VoicePrompt[] uniq = new VoicePrompt[uniqueCount];
      for (int u = 0; u < uniqueCount; u++) {
        int tokLen = bb.getInt();
        int featT = bb.getInt();
        long[] tokens = new long[tokLen];
        for (int i = 0; i < tokLen; i++) tokens[i] = bb.getInt();
        float[] xVec = new float[X_VEC_DIM];
        for (int i = 0; i < X_VEC_DIM; i++) xVec[i] = bb.getFloat();
        int featSize = featT * MEL_BINS;
        float[] feat = new float[featSize];
        for (int i = 0; i < featSize; i++) {
          feat[i] = halfToFloat(bb.getShort() & 0xFFFF);
        }
        uniq[u] = new VoicePrompt(tokens, xVec, feat, featT);
      }

      VoicePrompt[] mapped = new VoicePrompt[modeCount];
      for (int m = 0; m < modeCount; m++) {
        int uid = Math.max(0, Math.min(uniqueCount - 1, modeToIdx[m]));
        mapped[m] = uniq[uid];
      }
      cachedPrompts = mapped;
    }
    int idx = Math.max(0, Math.min(cachedPrompts.length - 1, mode - 1));
    return cachedPrompts[idx];
  }

  // ===== ORT SESSION MANAGEMENT WITH ADAPTIVE LOW-RAM GUARD =====

  private static boolean isLowRamDevice() {
    try {
      Context app = ApplicationLoader.applicationContext;
      if (app == null) return false;
      ActivityManager am = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
      if (am == null) return false;
      ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
      am.getMemoryInfo(mi);
      return mi.totalMem > 0 && mi.totalMem <= 5_000_000_000L;
    } catch (Throwable ignored) {
      return false;
    }
  }

  private static OrtSession.SessionOptions buildSessionOptions() throws Exception {
    OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
    // NO_OPT on ONNX Runtime Android 1.32.0 eliminates CreateSession stall and is 3.2x faster on ARM64
    opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT);
    int cores = Runtime.getRuntime().availableProcessors();
    // 4 threads is verified optimal on 6-8 core ARM64 (avoids big.LITTLE spillover)
    int threads = (cores >= 6) ? 4 : Math.max(2, Math.min(4, cores));
    opts.setIntraOpNumThreads(threads);
    opts.setInterOpNumThreads(1);
    return opts;
  }

  private static void closeEncoderLocked() {
    if (encSession != null) {
      try { encSession.close(); } catch (Throwable ignored) {}
      encSession = null;
    }
  }

  private static void closeDecoderLocked() {
    if (decSession != null) {
      try { decSession.close(); } catch (Throwable ignored) {}
      decSession = null;
    }
  }

  private static void closeAllSessionsLocked() {
    closeEncoderLocked();
    closeDecoderLocked();
  }

  private static void ensureEnvLocked() {
    if (ortEnv == null) ortEnv = OrtEnvironment.getEnvironment();
  }

  private static void ensureEncoderLocked() throws Exception {
    ensureEnvLocked();
    if (encSession == null) {
      Context app = ApplicationLoader.applicationContext;
      File f = new File(modelDir(app), ENC_FILE);
      try (OrtSession.SessionOptions opts = buildSessionOptions()) {
        encSession = ortEnv.createSession(f.getAbsolutePath(), opts);
      } catch (Throwable t) {
        if (decSession != null) {
          closeDecoderLocked();
          try (OrtSession.SessionOptions opts = buildSessionOptions()) {
            encSession = ortEnv.createSession(f.getAbsolutePath(), opts);
          } catch (Throwable t2) {
            throw new RuntimeException("[cb_enc_load] " + t2.getMessage(), t2);
          }
        } else {
          throw new RuntimeException("[cb_enc_load] " + t.getMessage(), t);
        }
      }
    }
    touchIdleTimerLocked();
  }

  private static void ensureDecoderLocked() throws Exception {
    ensureEnvLocked();
    if (decSession == null) {
      Context app = ApplicationLoader.applicationContext;
      File f = new File(modelDir(app), DEC_FILE);
      try (OrtSession.SessionOptions opts = buildSessionOptions()) {
        decSession = ortEnv.createSession(f.getAbsolutePath(), opts);
      } catch (Throwable t) {
        if (encSession != null) {
          closeEncoderLocked();
          try (OrtSession.SessionOptions opts = buildSessionOptions()) {
            decSession = ortEnv.createSession(f.getAbsolutePath(), opts);
          } catch (Throwable t2) {
            throw new RuntimeException("[cb_dec_load] " + t2.getMessage(), t2);
          }
        } else {
          throw new RuntimeException("[cb_dec_load] " + t.getMessage(), t);
        }
      }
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
    float[] audio24 = resampleShortToFloat(inPcm, inSr, MODEL_SR);
    if (audio24.length < 4800) return null; // < 0.2s
    if (cancelFlag != null && cancelFlag.get()) return null;

    prepareCleanInput(audio24);
    float totalSec = audio24.length / (float) MODEL_SR;

    // Plan chunk spans (single chunk up to 6.5s; 5.0s overlapping chunks for longer messages)
    List<int[]> spans = new ArrayList<>();
    if (audio24.length <= MAX_SINGLE_SAMPLES) {
      spans.add(new int[]{0, audio24.length});
    } else {
      int step = CHUNK_SAMPLES - OVERLAP_SAMPLES;
      for (int s = 0; s < audio24.length; s += step) {
        int e = Math.min(audio24.length, s + CHUNK_SAMPLES);
        if (audio24.length - e < MODEL_SR + OVERLAP_SAMPLES) {
          e = audio24.length;
        }
        if (e - s < 2400) break;
        spans.add(new int[]{s, e});
        if (e >= audio24.length) break;
      }
    }
    int totalChunks = spans.size();
    if (totalChunks == 0) return null;

    boolean lowRam = isLowRamDevice();
    float[] finalOut;

    synchronized (ORT_LOCK) {
      VoicePrompt prompt = getPromptLocked(mode);
      if (cancelFlag != null && cancelFlag.get()) return null;

      // Stage 1: Encode ALL source chunks with speech_encoder_q8 (~0.3s each)
      DrgVoiceProgress.update(12, 20, DrgLang.get("vai_stage_prep"));
      if (lowRam && decSession != null) closeDecoderLocked();
      ensureEncoderLocked();
      if (cancelFlag != null && cancelFlag.get()) return null;

      List<long[]> chunkTokens = new ArrayList<>(totalChunks);
      for (int i = 0; i < totalChunks; i++) {
        if (cancelFlag != null && cancelFlag.get()) return null;
        int[] sp = spans.get(i);
        float[] seg = (sp[0] == 0 && sp[1] == audio24.length)
            ? audio24
            : Arrays.copyOfRange(audio24, sp[0], sp[1]);
        DrgVoiceProgress.update(20 + (i * 6) / totalChunks, 26, String.format("0.0 / %.1f s", totalSec));
        long[] toks = runSpeechEncoderLocked(seg);
        if (toks == null || toks.length == 0) {
          throw new RuntimeException("[cb_enc_run] empty speech tokens");
        }
        chunkTokens.add(toks);
      }

      if (lowRam) {
        closeEncoderLocked();
      }
      if (cancelFlag != null && cancelFlag.get()) return null;

      // Stage 2: Load conditional_decoder_q8 and synthesize 24 kHz studio waveform
      DrgVoiceProgress.update(26, 36, DrgLang.get("vai_stage_prep"));
      ensureDecoderLocked();
      if (cancelFlag != null && cancelFlag.get()) return null;

      if (totalChunks == 1) {
        String timeSub = String.format("%.1f / %.1f s", totalSec, totalSec);
        DrgVoiceProgress.update(36, 89, timeSub);
        float[] wav = runConditionalDecoderLocked(chunkTokens.get(0), prompt);
        if (cancelFlag != null && cancelFlag.get()) return null;
        if (wav == null || wav.length < 1000) return null;
        DrgVoiceProgress.update(90, 92, timeSub);
        finalOut = wav;
      } else {
        float[] outAccum = new float[audio24.length + MODEL_SR];
        float[] weightAccum = new float[audio24.length + MODEL_SR];
        int maxWritten = audio24.length;

        for (int i = 0; i < totalChunks; i++) {
          if (cancelFlag != null && cancelFlag.get()) return null;
          int[] sp = spans.get(i);
          int start = sp[0];
          int end = sp[1];
          int segLen = end - start;

          int cStart = 34 + (i * 56) / totalChunks;
          int cEnd = Math.min(90, 34 + ((i + 1) * 56) / totalChunks);
          String timeSub = String.format("%.1f / %.1f s", Math.min(totalSec, end / (float) MODEL_SR), totalSec);
          DrgVoiceProgress.update(cStart, Math.max(cStart + 2, cEnd - 1), timeSub);

          float[] wav = runConditionalDecoderLocked(chunkTokens.get(i), prompt);
          if (cancelFlag != null && cancelFlag.get()) return null;
          if (wav == null || wav.length == 0) continue;

          int copyLen = (i == totalChunks - 1)
              ? Math.min(wav.length, outAccum.length - start)
              : Math.min(segLen, Math.min(wav.length, outAccum.length - start));
          int fade = Math.min(OVERLAP_SAMPLES, copyLen / 4);
          for (int k = 0; k < copyLen; k++) {
            float w = 1.0f;
            if (i > 0 && k < fade) {
              w = (float) (0.5 - 0.5 * Math.cos(Math.PI * k / fade));
            } else if (i < totalChunks - 1 && k >= copyLen - fade) {
              int rem = copyLen - 1 - k;
              w = (float) (0.5 - 0.5 * Math.cos(Math.PI * rem / fade));
            }
            outAccum[start + k] += wav[k] * w;
            weightAccum[start + k] += w;
          }
          if (start + copyLen > maxWritten) maxWritten = start + copyLen;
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

    return new ConvertedAudio(finalOut, MODEL_SR);
  }

  private static long[] runSpeechEncoderLocked(float[] audio24) throws Exception {
    try (OnnxTensor inT = OnnxTensor.createTensor(
        ortEnv, FloatBuffer.wrap(audio24), new long[]{1, audio24.length})) {
      Set<String> outNames = encSession.getOutputNames();
      Set<String> req = outNames.contains("audio_tokens")
          ? Collections.singleton("audio_tokens")
          : outNames;
      try (OrtSession.Result res = encSession.run(Collections.singletonMap("audio_values", inT), req)) {
        Object val = null;
        for (Map.Entry<String, OnnxValue> e : res) {
          if ("audio_tokens".equals(e.getKey())) {
            val = e.getValue().getValue();
            break;
          }
        }
        if (val == null && res.size() > 0) {
          val = res.get(Math.min(1, res.size() - 1)).getValue();
        }
        if (val instanceof long[][]) {
          return ((long[][]) val)[0];
        } else if (val instanceof long[]) {
          return (long[]) val;
        } else if (val instanceof int[][]) {
          int[] a = ((int[][]) val)[0];
          long[] out = new long[a.length];
          for (int i = 0; i < a.length; i++) out[i] = a[i];
          return out;
        }
      }
    } catch (Throwable t) {
      throw new RuntimeException("[cb_enc_run] " + t.getMessage(), t);
    }
    return null;
  }

  private static float[] runConditionalDecoderLocked(long[] srcTokens, VoicePrompt prompt) throws Exception {
    int pLen = prompt.tokens.length;
    int sLen = srcTokens.length;
    long[] fullTokens = new long[pLen + sLen];
    System.arraycopy(prompt.tokens, 0, fullTokens, 0, pLen);
    System.arraycopy(srcTokens, 0, fullTokens, pLen, sLen);

    try (OnnxTensor tTok = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(fullTokens), new long[]{1, fullTokens.length});
         OnnxTensor tEmb = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(prompt.xVector), new long[]{1, X_VEC_DIM});
         OnnxTensor tFeat = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(prompt.speakerFeat), new long[]{1, prompt.featT, MEL_BINS})) {
      Map<String, OnnxTensor> ins = new HashMap<>(4);
      ins.put("speech_tokens", tTok);
      ins.put("speaker_embeddings", tEmb);
      ins.put("speaker_features", tFeat);
      try (OrtSession.Result res = decSession.run(ins)) {
        Object val = res.get(0).getValue();
        if (val instanceof float[][]) {
          return ((float[][]) val)[0];
        } else if (val instanceof float[][][]) {
          return ((float[][][]) val)[0][0];
        } else if (val instanceof float[]) {
          return (float[]) val;
        }
      }
    } catch (Throwable t) {
      throw new RuntimeException("[cb_dec_run] " + t.getMessage(), t);
    }
    return null;
  }

  // ===== AUDIO INPUT CONDITIONING & CUBIC RESAMPLING =====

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
    // Gentle boost ONLY if recording is extremely quiet (e.g. whisper/far mic), never over-amplify noise
    float gain = (peak > 0.005f && peak < 0.15f) ? Math.min(3.5f, 0.35f / peak) : 1.0f;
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
    // Anti-aliasing 5-tap symmetric lowpass before downsampling (48k -> 24k)
    if (sr > outSr) {
      float[] lp = new float[f.length];
      int n = f.length;
      if (n >= 5) {
        lp[0] = f[0];
        lp[1] = 0.25f * f[0] + 0.5f * f[1] + 0.25f * f[2];
        for (int i = 2; i < n - 2; i++) {
          lp[i] = 0.0625f * f[i - 2] + 0.25f * f[i - 1] + 0.375f * f[i] + 0.25f * f[i + 1] + 0.0625f * f[i + 2];
        }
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
