package org.telegram.messenger;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Free Online HD GPU Voice Conversion client (Seed-VC v2 on NVIDIA A10G via HuggingFace Spaces).
 * - Produces 10/10 indistinguishable human voices directly from curated target reference clips
 *   (including the user's custom female reference clips in APK assets).
 * - Caches uploaded reference paths per session (~3.5-6s turnaround per voice note).
 * - Automatically detects offline state or temporary ZeroGPU quota cooldown and immediately
 *   returns null so DrgVoiceAI falls back seamlessly to local offline 22.05 kHz OpenVoice V2.
 */
public class DrgVoiceCloud {
  private static final String SEEDVC_SPACE = "https://plachta-seed-vc.hf.space";
  private static final String MEANVC_SPACE = "https://hugging-apps-meanvc2-voice-conversion.hf.space";

  private static final int UPLOAD_SR = 16000;
  private static final int MAX_SINGLE_CHUNK_SAMPLES = UPLOAD_SR * 25; // 25s max per GPU pass
  private static final int CHUNK_SAMPLES = UPLOAD_SR * 22;
  private static final int OVERLAP_SAMPLES = UPLOAD_SR / 3;           // 333ms cosine crossfade

  private static volatile long seedVcCooldownUntilMs = 0L;
  private static volatile long meanVcCooldownUntilMs = 0L;

  private static final class CachedRef {
    final String remotePath;
    final long savedAtMs;
    CachedRef(String remotePath, long savedAtMs) {
      this.remotePath = remotePath;
      this.savedAtMs = savedAtMs;
    }
  }

  private static final Map<String, CachedRef> REF_CACHE = new ConcurrentHashMap<>();

  public static boolean isOnline() {
    try {
      Context app = ApplicationLoader.applicationContext;
      if (app == null) return false;
      ConnectivityManager cm = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
      if (cm == null) return true;
      NetworkInfo ni = cm.getActiveNetworkInfo();
      return ni != null && ni.isConnected();
    } catch (Throwable ignored) {
      return true;
    }
  }

  public static boolean isCloudAvailableNow() {
    if (!isOnline()) return false;
    long now = SystemClock.uptimeMillis();
    return now >= seedVcCooldownUntilMs || now >= meanVcCooldownUntilMs;
  }

  private static String assetNameForMode(int mode) {
    switch (mode) {
      case 1:  return "drg_voice_ref_1.m4a";  // Soft Female (user reference 1)
      case 2:  return "drg_voice_ref_2.m4a";  // Velvet Female (user reference 2)
      case 3:  return "drg_voice_ref_3.m4a";  // Soft Male
      case 4:  return "drg_voice_ref_4.m4a";  // Deep Male
      case 5:  return "drg_voice_ref_3.m4a";  // Robotic (+ studio vocoder FX)
      case 6:  return "drg_voice_ref_6.m4a";  // Child
      case 7:  return "drg_voice_ref_7.m4a";  // Studio Radio (+ FM broadcast FX)
      case 8:  return "drg_voice_ref_8.m4a";  // Mickey Mouse
      case 9:  return "drg_voice_ref_9.m4a";  // Demon (+ cavern echo FX)
      case 10: return "drg_voice_ref_7.m4a";  // Walkie-Talkie (+ radio bandpass FX)
      case 11: return "drg_voice_ref_11.m4a"; // Anime
      case 12: return "drg_voice_ref_12.m4a"; // Armor Pierced (+ tank intercom FX)
      default: return "drg_voice_ref_1.m4a";
    }
  }

  // Returns true for modes where Seed-VC's pure natural voice should NOT be altered with heavy EQ
  public static boolean isPureNaturalCloudMode(int mode) {
    return mode == 1 || mode == 2 || mode == 3 || mode == 4 || mode == 6 || mode == 8 || mode == 11;
  }

  public static DrgRvcEngine.ConvertedAudio convert(short[] inPcm, int inSr, int mode, AtomicBoolean cancelFlag) {
    if (inPcm == null || inPcm.length < 1600 || mode <= 0 || !isCloudAvailableNow()) {
      return null;
    }
    if (cancelFlag != null && cancelFlag.get()) return null;

    try {
      short[] pcm16 = resampleShortTo16k(inPcm, inSr);
      if (pcm16.length < 3200) return null;

      String assetName = assetNameForMode(mode);
      byte[] refBytes = readAssetBytes(assetName);
      if (refBytes == null || refBytes.length < 1000) return null;

      if (pcm16.length <= MAX_SINGLE_CHUNK_SAMPLES) {
        return convertChunkCloud(pcm16, refBytes, assetName, 10, 88, cancelFlag);
      }

      // Chunk long audio (> 25s) smoothly with 333ms cosine crossfade
      int step = CHUNK_SAMPLES - OVERLAP_SAMPLES;
      int totalChunks = 0;
      for (int s = 0; s < pcm16.length; s += step) {
        int e = Math.min(pcm16.length, s + CHUNK_SAMPLES);
        if (e - s < 3200) break;
        totalChunks++;
        if (e >= pcm16.length) break;
      }
      if (totalChunks < 1) totalChunks = 1;

      int outSr = 0;
      float[] outAccum = null;
      float[] wAccum = null;
      int cIdx = 0;
      for (int start = 0; start < pcm16.length; start += step) {
        if (cancelFlag != null && cancelFlag.get()) return null;
        int end = Math.min(pcm16.length, start + CHUNK_SAMPLES);
        if (end - start < 3200) break;
        int p0 = 10 + (cIdx * 78) / totalChunks;
        int p1 = 10 + ((cIdx + 1) * 78) / totalChunks;
        short[] slice = Arrays.copyOfRange(pcm16, start, end);
        DrgRvcEngine.ConvertedAudio conv = convertChunkCloud(slice, refBytes, assetName, p0, p1, cancelFlag);
        if (conv == null || conv.samples == null || conv.samples.length < 1000) {
          return null; // Fall back cleanly to offline OpenVoice V2 for the whole message
        }
        if (outSr <= 0) {
          outSr = conv.sampleRate;
          int totalOutLen = (int) Math.ceil((double) pcm16.length * outSr / UPLOAD_SR) + 2048;
          outAccum = new float[totalOutLen];
          wAccum = new float[totalOutLen];
        }
        int outStart = (int) Math.round((double) start * outSr / UPLOAD_SR);
        int copyLen = Math.min(conv.samples.length, outAccum.length - outStart);
        int fade = Math.min((int) (OVERLAP_SAMPLES * (double) outSr / UPLOAD_SR), copyLen / 4);
        for (int i = 0; i < copyLen; i++) {
          float w = 1.0f;
          if (start > 0 && i < fade) {
            w = (float) (0.5 - 0.5 * Math.cos(Math.PI * i / fade));
          } else if (end < pcm16.length && i >= copyLen - fade) {
            int rem = copyLen - 1 - i;
            w = (float) (0.5 - 0.5 * Math.cos(Math.PI * rem / fade));
          }
          outAccum[outStart + i] += conv.samples[i] * w;
          wAccum[outStart + i] += w;
        }
        cIdx++;
        if (end >= pcm16.length) break;
      }

      if (outAccum == null || outSr <= 0) return null;
      int finalLen = Math.min(outAccum.length, (int) Math.round((double) pcm16.length * outSr / UPLOAD_SR));
      float[] res = new float[Math.max(1, finalLen)];
      for (int i = 0; i < res.length; i++) {
        res[i] = wAccum[i] > 1e-4f ? (outAccum[i] / wAccum[i]) : outAccum[i];
      }
      return new DrgRvcEngine.ConvertedAudio(res, outSr);
    } catch (Throwable t) {
      FileLog.e("DrgVoiceCloud: convert failed, using offline fallback", t);
      return null;
    }
  }

  private static DrgRvcEngine.ConvertedAudio convertChunkCloud(
      short[] pcm16, byte[] refBytes, String refAssetName,
      int pStart, int pEnd, AtomicBoolean cancelFlag) {
    byte[] wavBytes = buildWav16kBytes(pcm16);
    long now = SystemClock.uptimeMillis();

    // 1. Primary: Seed-VC v2 (NVIDIA A10G GPU, 10/10 studio realism)
    if (now >= seedVcCooldownUntilMs) {
      DrgRvcEngine.ConvertedAudio res = callSeedVc(wavBytes, refBytes, refAssetName, pStart, pEnd, cancelFlag, false);
      if (res != null) return res;
      if (cancelFlag != null && cancelFlag.get()) return null;
    }

    // 2. Secondary GPU mirror: MeanVC2 (if Seed-VC temporarily down without IP-wide quota block)
    now = SystemClock.uptimeMillis();
    if (now >= meanVcCooldownUntilMs) {
      DrgRvcEngine.ConvertedAudio res = callMeanVc2(wavBytes, refBytes, refAssetName, pStart, pEnd, cancelFlag);
      if (res != null) return res;
    }
    return null;
  }

  private static DrgRvcEngine.ConvertedAudio callSeedVc(
      byte[] wavBytes, byte[] refBytes, String refAssetName,
      int pStart, int pEnd, AtomicBoolean cancelFlag, boolean isRetry) {
    try {
      int pUp = pStart + (pEnd - pStart) / 5;
      int pInf = pStart + ((pEnd - pStart) * 4) / 5;
      DrgVoiceProgress.update(pStart, pUp, "Cloud HD");

      String srcRemote = uploadGradioFile(SEEDVC_SPACE, "src.wav", "audio/wav", wavBytes, cancelFlag);
      if (srcRemote == null || (cancelFlag != null && cancelFlag.get())) return null;

      String cacheKey = SEEDVC_SPACE + "|" + refAssetName;
      String refRemote = getCachedRef(cacheKey);
      boolean usedCache = (refRemote != null);
      if (refRemote == null) {
        refRemote = uploadGradioFile(SEEDVC_SPACE, refAssetName, "audio/mp4", refBytes, cancelFlag);
        if (refRemote == null || (cancelFlag != null && cancelFlag.get())) return null;
        REF_CACHE.put(cacheKey, new CachedRef(refRemote, SystemClock.uptimeMillis()));
      }

      DrgVoiceProgress.update(pUp, pInf, "Cloud HD");

      JSONObject srcObj = new JSONObject();
      srcObj.put("path", srcRemote);
      srcObj.put("meta", new JSONObject().put("_type", "gradio.FileData"));

      JSONObject refObj = new JSONObject();
      refObj.put("path", refRemote);
      refObj.put("meta", new JSONObject().put("_type", "gradio.FileData"));

      JSONArray dataArr = new JSONArray();
      dataArr.put(srcObj);
      dataArr.put(refObj);
      dataArr.put(20);    // diffusion_steps: 20 = studio 10/10 & fast on A10G
      dataArr.put(1.0);   // length_adjust
      dataArr.put(0.0);   // intelligebility_cfg_rate
      dataArr.put(0.7);   // similarity_cfg_rate
      dataArr.put(0.9);   // top_p
      dataArr.put(1.0);   // temperature
      dataArr.put(1.0);   // repetition_penalty
      dataArr.put(false); // convert_style
      dataArr.put(false); // anonymization_only

      String payload = new JSONObject().put("data", dataArr).toString();
      String eventId = postGradioCall(SEEDVC_SPACE + "/gradio_api/call/predict", payload);
      if (eventId == null || (cancelFlag != null && cancelFlag.get())) return null;

      SseOutcome out = readGradioSse(SEEDVC_SPACE + "/gradio_api/call/predict/" + eventId, cancelFlag);
      if (out.cancelled) return null;
      if (out.error != null) {
        String low = out.error.toLowerCase();
        if (usedCache && !isRetry && !low.contains("quota") && !low.contains("zerogpu") && !"null".equals(low.trim())) {
          REF_CACHE.remove(cacheKey);
          return callSeedVc(wavBytes, refBytes, refAssetName, pStart, pEnd, cancelFlag, true);
        }
        // ZeroGPU anonymous IP quota pause (often arrives as error: null or mentions ZeroGPU/quota)
        seedVcCooldownUntilMs = SystemClock.uptimeMillis() + 180_000L;
        if (low.contains("quota") || low.contains("zerogpu") || "null".equals(low.trim())) {
          meanVcCooldownUntilMs = SystemClock.uptimeMillis() + 180_000L;
        }
        return null;
      }
      if (out.completeJson == null) return null;

      DrgVoiceProgress.update(pInf, pEnd, "Cloud HD");
      JSONArray arr = new JSONArray(out.completeJson);
      JSONObject item = (arr.length() > 1 && !arr.isNull(1)) ? arr.optJSONObject(1) : arr.optJSONObject(0);
      if (item == null) return null;
      String audioUrl = item.optString("url", "");
      if (audioUrl.isEmpty()) {
        String p = item.optString("path", "");
        if (p.isEmpty()) return null;
        audioUrl = SEEDVC_SPACE + "/gradio_api/file=" + p;
      }
      byte[] resultWav = downloadBytes(audioUrl, cancelFlag);
      if (resultWav == null || resultWav.length < 100) return null;
      return decodeWavBytes(resultWav);
    } catch (Throwable t) {
      FileLog.e("DrgVoiceCloud: Seed-VC call failed", t);
      return null;
    }
  }

  private static DrgRvcEngine.ConvertedAudio callMeanVc2(
      byte[] wavBytes, byte[] refBytes, String refAssetName,
      int pStart, int pEnd, AtomicBoolean cancelFlag) {
    try {
      String srcRemote = uploadGradioFile(MEANVC_SPACE, "src.wav", "audio/wav", wavBytes, cancelFlag);
      if (srcRemote == null || (cancelFlag != null && cancelFlag.get())) return null;

      String cacheKey = MEANVC_SPACE + "|" + refAssetName;
      String refRemote = getCachedRef(cacheKey);
      if (refRemote == null) {
        refRemote = uploadGradioFile(MEANVC_SPACE, refAssetName, "audio/mp4", refBytes, cancelFlag);
        if (refRemote == null || (cancelFlag != null && cancelFlag.get())) return null;
        REF_CACHE.put(cacheKey, new CachedRef(refRemote, SystemClock.uptimeMillis()));
      }

      JSONObject srcObj = new JSONObject();
      srcObj.put("path", srcRemote);
      srcObj.put("meta", new JSONObject().put("_type", "gradio.FileData"));

      JSONObject refObj = new JSONObject();
      refObj.put("path", refRemote);
      refObj.put("meta", new JSONObject().put("_type", "gradio.FileData"));

      JSONArray dataArr = new JSONArray();
      dataArr.put(srcObj);
      dataArr.put(refObj);
      dataArr.put("120 ms chunk + 40 ms lookahead (best quality)");
      dataArr.put(4);
      dataArr.put(0);

      String payload = new JSONObject().put("data", dataArr).toString();
      String eventId = postGradioCall(MEANVC_SPACE + "/gradio_api/call/convert", payload);
      if (eventId == null || (cancelFlag != null && cancelFlag.get())) return null;

      SseOutcome out = readGradioSse(MEANVC_SPACE + "/gradio_api/call/convert/" + eventId, cancelFlag);
      if (out.cancelled) return null;
      if (out.error != null || out.completeJson == null) {
        meanVcCooldownUntilMs = SystemClock.uptimeMillis() + 180_000L;
        return null;
      }

      JSONArray arr = new JSONArray(out.completeJson);
      JSONObject item = arr.optJSONObject(0);
      if (item == null) return null;
      String audioUrl = item.optString("url", "");
      if (audioUrl.isEmpty()) {
        String p = item.optString("path", "");
        if (p.isEmpty()) return null;
        audioUrl = MEANVC_SPACE + "/gradio_api/file=" + p;
      }
      byte[] resultWav = downloadBytes(audioUrl, cancelFlag);
      if (resultWav == null || resultWav.length < 100) return null;
      return decodeWavBytes(resultWav);
    } catch (Throwable t) {
      FileLog.e("DrgVoiceCloud: MeanVC2 call failed", t);
      meanVcCooldownUntilMs = SystemClock.uptimeMillis() + 180_000L;
      return null;
    }
  }

  private static String getCachedRef(String key) {
    CachedRef cr = REF_CACHE.get(key);
    if (cr != null && (SystemClock.uptimeMillis() - cr.savedAtMs) < 900_000L) {
      return cr.remotePath;
    }
    return null;
  }

  private static String uploadGradioFile(
      String baseUrl, String fileName, String mime, byte[] data, AtomicBoolean cancelFlag) {
    HttpURLConnection conn = null;
    try {
      String boundary = "----DrgVoice" + UUID.randomUUID().toString().replace("-", "");
      conn = (HttpURLConnection) new URL(baseUrl + "/gradio_api/upload").openConnection();
      conn.setConnectTimeout(10000);
      conn.setReadTimeout(25000);
      conn.setDoOutput(true);
      conn.setRequestMethod("POST");
      conn.setRequestProperty("User-Agent", "DrgGram-Android");
      conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

      String head = "--" + boundary + "\r\n"
          + "Content-Disposition: form-data; name=\"files\"; filename=\"" + fileName + "\"\r\n"
          + "Content-Type: " + mime + "\r\n\r\n";
      String tail = "\r\n--" + boundary + "--\r\n";

      try (OutputStream os = conn.getOutputStream()) {
        os.write(head.getBytes("UTF-8"));
        os.write(data);
        os.write(tail.getBytes("UTF-8"));
        os.flush();
      }
      if (cancelFlag != null && cancelFlag.get()) return null;
      if (conn.getResponseCode() != 200) return null;
      String body = readStreamUtf8(conn.getInputStream());
      JSONArray arr = new JSONArray(body);
      return arr.length() > 0 ? arr.getString(0) : null;
    } catch (Throwable ignored) {
      return null;
    } finally {
      if (conn != null) conn.disconnect();
    }
  }

  private static String postGradioCall(String url, String jsonBody) {
    HttpURLConnection conn = null;
    try {
      conn = (HttpURLConnection) new URL(url).openConnection();
      conn.setConnectTimeout(10000);
      conn.setReadTimeout(20000);
      conn.setDoOutput(true);
      conn.setRequestMethod("POST");
      conn.setRequestProperty("User-Agent", "DrgGram-Android");
      conn.setRequestProperty("Content-Type", "application/json");
      try (OutputStream os = conn.getOutputStream()) {
        os.write(jsonBody.getBytes("UTF-8"));
        os.flush();
      }
      if (conn.getResponseCode() != 200) return null;
      String body = readStreamUtf8(conn.getInputStream());
      return new JSONObject(body).optString("event_id", null);
    } catch (Throwable ignored) {
      return null;
    } finally {
      if (conn != null) conn.disconnect();
    }
  }

  private static final class SseOutcome {
    String completeJson;
    String error;
    boolean cancelled;
  }

  private static SseOutcome readGradioSse(String url, AtomicBoolean cancelFlag) {
    SseOutcome out = new SseOutcome();
    HttpURLConnection conn = null;
    try {
      conn = (HttpURLConnection) new URL(url).openConnection();
      conn.setConnectTimeout(10000);
      conn.setReadTimeout(45000);
      conn.setRequestProperty("User-Agent", "DrgGram-Android");
      conn.setRequestProperty("Accept", "text/event-stream");
      if (conn.getResponseCode() != 200) {
        out.error = "http_" + conn.getResponseCode();
        return out;
      }
      try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
        String curEvent = "";
        String line;
        while ((line = br.readLine()) != null) {
          if (cancelFlag != null && cancelFlag.get()) {
            out.cancelled = true;
            return out;
          }
          String trimmed = line.trim();
          if (trimmed.startsWith("event:")) {
            curEvent = trimmed.substring(6).trim();
          } else if (trimmed.startsWith("data:")) {
            String d = trimmed.substring(5).trim();
            if ("error".equals(curEvent)) {
              out.error = d;
              return out;
            }
            if ("complete".equals(curEvent)) {
              out.completeJson = d;
              return out;
            }
          }
        }
      }
    } catch (Throwable t) {
      out.error = t.getMessage() != null ? t.getMessage() : "io_err";
    } finally {
      if (conn != null) conn.disconnect();
    }
    return out;
  }

  private static byte[] downloadBytes(String urlStr, AtomicBoolean cancelFlag) {
    HttpURLConnection conn = null;
    try {
      conn = (HttpURLConnection) new URL(urlStr).openConnection();
      conn.setConnectTimeout(12000);
      conn.setReadTimeout(30000);
      conn.setInstanceFollowRedirects(true);
      conn.setRequestProperty("User-Agent", "DrgGram-Android");
      if (conn.getResponseCode() != 200) return null;
      try (InputStream is = new BufferedInputStream(conn.getInputStream(), 32768)) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(65536);
        byte[] buf = new byte[16384];
        int n;
        while ((n = is.read(buf)) > 0) {
          if (cancelFlag != null && cancelFlag.get()) return null;
          bos.write(buf, 0, n);
        }
        return bos.toByteArray();
      }
    } catch (Throwable ignored) {
      return null;
    } finally {
      if (conn != null) conn.disconnect();
    }
  }

  private static String readStreamUtf8(InputStream is) throws Exception {
    ByteArrayOutputStream bos = new ByteArrayOutputStream(1024);
    byte[] buf = new byte[4096];
    int n;
    while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
    return new String(bos.toByteArray(), "UTF-8");
  }

  private static byte[] readAssetBytes(String assetName) {
    try {
      Context app = ApplicationLoader.applicationContext;
      if (app == null) return null;
      try (InputStream is = app.getAssets().open(assetName)) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(40960);
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toByteArray();
      }
    } catch (Throwable ignored) {
      return null;
    }
  }

  private static short[] resampleShortTo16k(short[] in, int inSr) {
    if (inSr <= 0) inSr = 48000;
    if (inSr == UPLOAD_SR) return in;
    int outLen = Math.max(1, (int) Math.round((double) in.length * UPLOAD_SR / inSr));
    short[] out = new short[outLen];
    double ratio = (double) inSr / UPLOAD_SR;
    int n = in.length;
    for (int i = 0; i < outLen; i++) {
      double pos = i * ratio;
      int i0 = Math.max(0, Math.min(n - 1, (int) Math.floor(pos)));
      int i1 = Math.min(n - 1, i0 + 1);
      float f = (float) (pos - i0);
      float v = in[i0] * (1f - f) + in[i1] * f;
      out[i] = (short) Math.max(-32768, Math.min(32767, Math.round(v)));
    }
    return out;
  }

  private static byte[] buildWav16kBytes(short[] pcm) {
    int dataBytes = pcm.length * 2;
    ByteBuffer bb = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN);
    bb.put((byte) 'R').put((byte) 'I').put((byte) 'F').put((byte) 'F');
    bb.putInt(36 + dataBytes);
    bb.put((byte) 'W').put((byte) 'A').put((byte) 'V').put((byte) 'E');
    bb.put((byte) 'f').put((byte) 'm').put((byte) 't').put((byte) ' ');
    bb.putInt(16);        // PCM fmt chunk size
    bb.putShort((short) 1); // PCM
    bb.putShort((short) 1); // mono
    bb.putInt(UPLOAD_SR);
    bb.putInt(UPLOAD_SR * 2);
    bb.putShort((short) 2);
    bb.putShort((short) 16);
    bb.put((byte) 'd').put((byte) 'a').put((byte) 't').put((byte) 'a');
    bb.putInt(dataBytes);
    for (short s : pcm) bb.putShort(s);
    return bb.array();
  }

  // Standard RIFF/WAV decoder supporting 16/24/32-bit PCM & 32-bit IEEE float, mono or stereo
  private static DrgRvcEngine.ConvertedAudio decodeWavBytes(byte[] wav) {
    if (wav == null || wav.length < 44) return null;
    ByteBuffer bb = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
    if (wav[0] != 'R' || wav[1] != 'I' || wav[2] != 'F' || wav[3] != 'F') return null;

    int audioFmt = 1;
    int channels = 1;
    int sampleRate = 22050;
    int bitsPerSample = 16;
    int dataOff = -1;
    int dataLen = 0;

    int pos = 12;
    while (pos + 8 <= wav.length) {
      String id = new String(wav, pos, 4);
      int sz = bb.getInt(pos + 4);
      int chunkStart = pos + 8;
      if (sz < 0 || chunkStart + sz > wav.length) {
        if ("data".equals(id)) {
          dataOff = chunkStart;
          dataLen = Math.max(0, wav.length - chunkStart);
        }
        break;
      }
      if ("fmt ".equals(id) && sz >= 16) {
        audioFmt = bb.getShort(chunkStart) & 0xFFFF;
        channels = Math.max(1, bb.getShort(chunkStart + 2) & 0xFFFF);
        sampleRate = bb.getInt(chunkStart + 4);
        bitsPerSample = bb.getShort(chunkStart + 14) & 0xFFFF;
      } else if ("data".equals(id)) {
        dataOff = chunkStart;
        dataLen = sz;
        break;
      }
      pos = chunkStart + sz + (sz & 1);
    }

    if (dataOff < 0 || dataLen <= 0 || sampleRate <= 0) return null;
    int bytesPerSample = Math.max(1, bitsPerSample / 8);
    int frameStride = bytesPerSample * channels;
    int totalFrames = dataLen / frameStride;
    if (totalFrames < 500) return null;

    float[] out = new float[totalFrames];
    for (int f = 0; f < totalFrames; f++) {
      int base = dataOff + f * frameStride;
      float sum = 0f;
      for (int c = 0; c < channels; c++) {
        int o = base + c * bytesPerSample;
        if (audioFmt == 3 && bitsPerSample == 32) {
          sum += bb.getFloat(o);
        } else if (bitsPerSample == 16) {
          sum += bb.getShort(o) / 32768.0f;
        } else if (bitsPerSample == 24) {
          int v = (wav[o] & 0xFF) | ((wav[o + 1] & 0xFF) << 8) | (wav[o + 2] << 16);
          sum += v / 8388608.0f;
        } else if (bitsPerSample == 32) {
          sum += bb.getInt(o) / 2147483648.0f;
        }
      }
      out[f] = Math.max(-1f, Math.min(1f, sum / channels));
    }
    return new DrgRvcEngine.ConvertedAudio(out, sampleRate);
  }
}
