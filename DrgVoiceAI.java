package org.telegram.messenger;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 100% Offline Studio 40-48 kHz RVC v2 Neural AI Voice Conversion controller for DrgGram.
 * - Captures clean raw PCM during voice messages & round video notes.
 * - Converts locally via 40-48 kHz RVC v2 ONNX (DrgRvcEngine) with zero servers/quotas.
 * - Applies verified studio post-FX for character/radio/demon/robot/tank presets.
 * - Calls & video calls remain on low-latency DrgVoice DSP (zero delay).
 */
public class DrgVoiceAI {
  private static final String CACHE_DIR_NAME = "drg_voice_ai";
  private static final int MAX_CAPTURE_SAMPLES = 48000 * 600; // cap raw capture at 10 minutes
  private static volatile boolean cancelCurrentRun = false;
  private static volatile long lastPromptToastMs = 0L;

  private static final Object CAP_LOCK = new Object();
  private static volatile boolean capturing = false;
  private static volatile int captureSr = 48000;
  private static volatile File captureFile = null;
  private static FileOutputStream captureFos = null;
  private static int captureSamples = 0;
  private static volatile boolean roundVideoCapturing = false;

  public static boolean isInstalled() {
    return DrgRvcEngine.isInstalled();
  }

  public static boolean isInstalled(Context ctx) {
    return DrgRvcEngine.isInstalled(ctx);
  }

  public static void promptInstallIfNeeded(final Context rawCtx, final int targetMode, final Runnable onReady) {
    DrgRvcEngine.promptInstallIfNeeded(rawCtx, targetMode, onReady);
  }

  // ===== RAW PCM CAPTURE DURING VOICE MESSAGE & VIDEO NOTE RECORDING =====

  public static boolean shouldCaptureCleanPcm() {
    return capturing && DrgPluginManager.getVoiceMode(UserConfig.selectedAccount) > 0 && isInstalled();
  }

  public static void beginRoundVideoCapture() {
    int mode = DrgPluginManager.getVoiceMode(UserConfig.selectedAccount);
    boolean ready = isInstalled();
    roundVideoCapturing = mode > 0 && ready;
    if (mode > 0 && !ready) notifyPackNeeded();
  }

  private static void notifyPackNeeded() {
    long now = android.os.SystemClock.uptimeMillis();
    if (now - lastPromptToastMs < 12_000L) return;
    lastPromptToastMs = now;
    DrgPluginManager.H.post(() -> {
      try {
        android.app.Activity act = org.telegram.ui.LaunchActivity.instance;
        if (act != null && !act.isFinishing()) {
          DrgRvcEngine.promptInstallIfNeeded(act, 1, null);
        } else {
          DrgPluginManager.toast(DrgLang.get("vai_badge_locked"));
        }
      } catch (Throwable ignored) {}
    });
  }

  public static void endRoundVideoCapture() {
    roundVideoCapturing = false;
  }

  public static boolean isRoundVideoRawMode() {
    return roundVideoCapturing && DrgPluginManager.getVoiceMode(UserConfig.selectedAccount) > 0 && isInstalled();
  }

  public static boolean shouldProcessVideoNote(int account) {
    return DrgPluginManager.getVoiceMode(account) > 0 && isInstalled();
  }

  public static boolean shouldProcessVoiceMessage(int account) {
    return DrgPluginManager.getVoiceMode(account) > 0 && isInstalled();
  }

  // ===== MP4 VIDEO NOTE (ROUND VIDEO) AI VOICE CONVERSION (ZERO VIDEO RE-ENCODE!) =====

  public static File processMp4VideoNoteIfNeeded(int account, File mp4File) {
    final int mode = DrgPluginManager.getVoiceMode(account);
    if (mp4File == null || !mp4File.exists() || mode <= 0 || !isInstalled()) {
      return mp4File;
    }
    final AtomicBoolean cancelFlag = new AtomicBoolean(false);
    cancelCurrentRun = false;
    boolean completedOk = false;
    DrgVoiceProgress.show(ApplicationLoader.applicationContext, DrgLang.get("vai_processing"), DrgLang.get("vai_stage_prep"), () -> {
      cancelCurrentRun = true;
      cancelFlag.set(true);
    });
    DrgVoiceProgress.update(4, 12, DrgLang.get("vai_stage_prep"));

    MediaExtractor vExt = null;
    MediaExtractor aExt = null;
    MediaMuxer muxer = null;
    File outMp4 = new File(mp4File.getParentFile(), mp4File.getName() + ".ai.mp4");
    try {
      // 1. Decode audio track from MP4 into mono 16-bit PCM
      aExt = new MediaExtractor();
      aExt.setDataSource(mp4File.getAbsolutePath());
      int audioTrackIdx = -1;
      MediaFormat inAudioFmt = null;
      for (int i = 0; i < aExt.getTrackCount(); i++) {
        MediaFormat f = aExt.getTrackFormat(i);
        String mime = f.getString(MediaFormat.KEY_MIME);
        if (mime != null && mime.startsWith("audio/")) {
          audioTrackIdx = i;
          inAudioFmt = f;
          break;
        }
      }
      if (audioTrackIdx < 0 || inAudioFmt == null) {
        return mp4File;
      }
      aExt.selectTrack(audioTrackIdx);
      int inSr = inAudioFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? inAudioFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 48000;
      int inCh = inAudioFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? inAudioFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
      short[] rawMono = decodeAudioTrackToMonoPcm(aExt, inAudioFmt, inCh);
      if (rawMono == null || rawMono.length < (int) (inSr * 0.4f)) {
        return mp4File;
      }

      // 2. Run 100% Offline 40-48 kHz Studio RVC v2 conversion
      DrgRvcEngine.ConvertedAudio conv = DrgRvcEngine.convert(rawMono, inSr, mode, cancelFlag);
      if (cancelCurrentRun || conv == null || conv.samples == null || conv.samples.length < 1000) {
        return mp4File;
      }
      float[] polished = finalizeSamples(conv.samples, conv.sampleRate, mode);
      DrgVoiceProgress.update(92, 99, DrgLang.get("vai_stage_enc"));
      short[] aiMono = resampleFloatToShort(polished, conv.sampleRate, inSr);
      if (aiMono == null || aiMono.length == 0) {
        return mp4File;
      }

      // 3. Remux original video track (copy stream, zero loss!) + newly AAC-encoded AI audio track
      vExt = new MediaExtractor();
      vExt.setDataSource(mp4File.getAbsolutePath());
      int videoTrackIdx = -1;
      MediaFormat inVideoFmt = null;
      for (int i = 0; i < vExt.getTrackCount(); i++) {
        MediaFormat f = vExt.getTrackFormat(i);
        String mime = f.getString(MediaFormat.KEY_MIME);
        if (mime != null && mime.startsWith("video/")) {
          videoTrackIdx = i;
          inVideoFmt = f;
          break;
        }
      }
      if (videoTrackIdx < 0 || inVideoFmt == null) {
        return mp4File;
      }
      vExt.selectTrack(videoTrackIdx);

      if (outMp4.exists()) outMp4.delete();
      muxer = new MediaMuxer(outMp4.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
      if (inVideoFmt.containsKey(MediaFormat.KEY_ROTATION)) {
        try { muxer.setOrientationHint(inVideoFmt.getInteger(MediaFormat.KEY_ROTATION)); } catch (Throwable ignored) {}
      }
      int muxVideoTrack = muxer.addTrack(inVideoFmt);

      MediaFormat aacFmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, inSr, 1);
      aacFmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
      aacFmt.setInteger(MediaFormat.KEY_BIT_RATE, 96000);
      aacFmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);

      MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
      enc.configure(aacFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
      enc.start();

      ByteArrayOutputStream aacData = new ByteArrayOutputStream();
      ArrayList<long[]> aacMeta = new ArrayList<>();
      MediaFormat actualAacFmt = encodeMonoPcmToAac(enc, aiMono, inSr, aacData, aacMeta);
      try { enc.stop(); } catch (Throwable ignored) {}
      try { enc.release(); } catch (Throwable ignored) {}

      if (actualAacFmt == null || aacMeta.isEmpty()) {
        outMp4.delete();
        return mp4File;
      }

      int muxAudioTrack = muxer.addTrack(actualAacFmt);
      muxer.start();

      ByteBuffer vBuf = ByteBuffer.allocateDirect(512 * 1024);
      MediaCodec.BufferInfo vInfo = new MediaCodec.BufferInfo();
      while (true) {
        vBuf.clear();
        int sz = vExt.readSampleData(vBuf, 0);
        if (sz < 0) break;
        vInfo.offset = 0;
        vInfo.size = sz;
        vInfo.presentationTimeUs = vExt.getSampleTime();
        int sf = vExt.getSampleFlags();
        vInfo.flags = ((sf & MediaExtractor.SAMPLE_FLAG_SYNC) != 0) ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
        muxer.writeSampleData(muxVideoTrack, vBuf, vInfo);
        vExt.advance();
      }

      byte[] allAac = aacData.toByteArray();
      ByteBuffer aBuf = ByteBuffer.wrap(allAac);
      MediaCodec.BufferInfo aInfo = new MediaCodec.BufferInfo();
      for (long[] m : aacMeta) {
        aInfo.offset = (int) m[0];
        aInfo.size = (int) m[1];
        aInfo.presentationTimeUs = m[2];
        aInfo.flags = (int) m[3];
        muxer.writeSampleData(muxAudioTrack, aBuf, aInfo);
      }

      muxer.stop();
      muxer.release();
      muxer = null;

      if (outMp4.exists() && outMp4.length() > 1000) {
        completedOk = true;
        DrgVoiceProgress.completeAndDismiss();
        if (mp4File.exists()) mp4File.delete();
        if (outMp4.renameTo(mp4File)) {
          return mp4File;
        }
        return outMp4;
      }
      outMp4.delete();
    } catch (Throwable t) {
      FileLog.e("DrgVoiceAI: processMp4VideoNoteIfNeeded failed", t);
      try { if (outMp4.exists()) outMp4.delete(); } catch (Throwable ignored2) {}
    } finally {
      if (!completedOk) DrgVoiceProgress.dismiss();
      try { if (muxer != null) muxer.release(); } catch (Throwable ignored) {}
      try { if (vExt != null) vExt.release(); } catch (Throwable ignored) {}
      try { if (aExt != null) aExt.release(); } catch (Throwable ignored) {}
    }
    return mp4File;
  }

  private static short[] decodeAudioTrackToMonoPcm(MediaExtractor ext, MediaFormat fmt, int chCount) {
    MediaCodec dec = null;
    try {
      String mime = fmt.getString(MediaFormat.KEY_MIME);
      if (mime == null) return null;
      dec = MediaCodec.createDecoderByType(mime);
      dec.configure(fmt, null, null, 0);
      dec.start();

      ByteArrayOutputStream pcmOut = new ByteArrayOutputStream(65536);
      MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
      boolean inDone = false, outDone = false;
      int ch = Math.max(1, chCount);
      int maxBytes = 48000 * 600 * 2;

      while (!outDone && pcmOut.size() < maxBytes) {
        if (!inDone) {
          int inIdx = dec.dequeueInputBuffer(10000);
          if (inIdx >= 0) {
            ByteBuffer inBuf = dec.getInputBuffer(inIdx);
            if (inBuf != null) {
              inBuf.clear();
              int sz = ext.readSampleData(inBuf, 0);
              if (sz < 0) {
                dec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                inDone = true;
              } else {
                dec.queueInputBuffer(inIdx, 0, sz, ext.getSampleTime(), 0);
                ext.advance();
              }
            }
          }
        }
        int outIdx = dec.dequeueOutputBuffer(info, 10000);
        if (outIdx >= 0) {
          ByteBuffer outBuf = dec.getOutputBuffer(outIdx);
          if (outBuf != null && info.size > 0) {
            outBuf.position(info.offset);
            outBuf.limit(info.offset + info.size);
            outBuf.order(ByteOrder.LITTLE_ENDIAN);
            int totalShorts = info.size / 2;
            int frames = totalShorts / ch;
            byte[] monoBytes = new byte[frames * 2];
            for (int f = 0; f < frames; f++) {
              int sum = 0;
              for (int c = 0; c < ch; c++) {
                sum += outBuf.getShort();
              }
              short avg = (short) (sum / ch);
              monoBytes[f * 2] = (byte) (avg & 0xFF);
              monoBytes[f * 2 + 1] = (byte) ((avg >> 8) & 0xFF);
            }
            pcmOut.write(monoBytes);
          }
          dec.releaseOutputBuffer(outIdx, false);
          if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
            outDone = true;
          }
        } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
          MediaFormat nf = dec.getOutputFormat();
          if (nf.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            ch = Math.max(1, nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
          }
        }
      }

      byte[] raw = pcmOut.toByteArray();
      int cnt = raw.length / 2;
      if (cnt <= 0) return null;
      short[] out = new short[cnt];
      ByteBuffer.wrap(raw, 0, cnt * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out);
      return out;
    } catch (Throwable ignored) {
      return null;
    } finally {
      if (dec != null) {
        try { dec.stop(); } catch (Throwable ignored) {}
        try { dec.release(); } catch (Throwable ignored) {}
      }
    }
  }

  private static MediaFormat encodeMonoPcmToAac(
      MediaCodec enc, short[] pcm, int sr,
      ByteArrayOutputStream aacData, ArrayList<long[]> aacMeta) {
    MediaFormat outFmt = null;
    MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    int pos = 0;
    boolean inDone = false, outDone = false;
    while (!outDone) {
      if (!inDone) {
        int inIdx = enc.dequeueInputBuffer(10000);
        if (inIdx >= 0) {
          ByteBuffer inBuf = enc.getInputBuffer(inIdx);
          if (inBuf != null) {
            inBuf.clear();
            inBuf.order(ByteOrder.LITTLE_ENDIAN);
            int maxSamples = inBuf.capacity() / 2;
            if (pos >= pcm.length) {
              enc.queueInputBuffer(inIdx, 0, 0, (pos * 1_000_000L) / sr, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
              inDone = true;
            } else {
              int n = Math.min(maxSamples, pcm.length - pos);
              for (int i = 0; i < n; i++) inBuf.putShort(pcm[pos + i]);
              long ptsUs = (pos * 1_000_000L) / sr;
              enc.queueInputBuffer(inIdx, 0, n * 2, ptsUs, 0);
              pos += n;
            }
          }
        }
      }
      int outIdx = enc.dequeueOutputBuffer(info, 10000);
      if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
        outFmt = enc.getOutputFormat();
      } else if (outIdx >= 0) {
        ByteBuffer outBuf = enc.getOutputBuffer(outIdx);
        if (outBuf != null && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
          outBuf.position(info.offset);
          outBuf.limit(info.offset + info.size);
          byte[] chunk = new byte[info.size];
          outBuf.get(chunk);
          long off = aacData.size();
          aacData.write(chunk, 0, chunk.length);
          aacMeta.add(new long[]{off, chunk.length, info.presentationTimeUs, info.flags});
        }
        enc.releaseOutputBuffer(outIdx, false);
        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
          outDone = true;
        }
      }
    }
    return outFmt;
  }

  public static void beginCapture(boolean isResume) {
    synchronized (CAP_LOCK) {
      int mode = DrgPluginManager.getVoiceMode(UserConfig.selectedAccount);
      if (mode <= 0 || !isInstalled()) {
        capturing = false;
        if (mode > 0 && !isResume) notifyPackNeeded();
        return;
      }
      try {
        if (!isResume) {
          closeCaptureLocked(true);
          File dir = new File(ApplicationLoader.applicationContext.getCacheDir(), CACHE_DIR_NAME);
          if (!dir.exists()) dir.mkdirs();
          captureFile = new File(dir, "rec_raw.pcm");
          captureFos = new FileOutputStream(captureFile, false);
          captureSamples = 0;
        } else if (captureFile != null && captureFos == null) {
          captureFos = new FileOutputStream(captureFile, true);
        }
        capturing = true;
      } catch (Throwable ignored) {
        capturing = false;
      }
    }
  }

  public static void cancelCapture() {
    synchronized (CAP_LOCK) {
      capturing = false;
      closeCaptureLocked(true);
    }
  }

  private static void closeCaptureLocked(boolean deleteFile) {
    if (captureFos != null) {
      try { captureFos.flush(); } catch (Throwable ignored) {}
      try { captureFos.close(); } catch (Throwable ignored) {}
      captureFos = null;
    }
    if (deleteFile && captureFile != null) {
      try { captureFile.delete(); } catch (Throwable ignored) {}
      captureFile = null;
      captureSamples = 0;
    }
  }

  public static void appendPcmByteBuffer(ByteBuffer buf, int len, int sr) {
    if (!capturing || buf == null || len < 2) return;
    synchronized (CAP_LOCK) {
      if (!capturing || captureFos == null || captureSamples >= MAX_CAPTURE_SAMPLES) return;
      try {
        captureSr = sr > 0 ? sr : 48000;
        byte[] tmp = new byte[len];
        int oldPos = buf.position();
        buf.position(0);
        buf.get(tmp, 0, len);
        buf.position(oldPos);
        captureFos.write(tmp);
        captureSamples += len / 2;
      } catch (Throwable ignored) {}
    }
  }

  public static void appendPcmShorts(short[] s, int off, int len, int sr) {
    if (!capturing || s == null || len <= 0) return;
    synchronized (CAP_LOCK) {
      if (!capturing || captureFos == null || captureSamples >= MAX_CAPTURE_SAMPLES) return;
      try {
        captureSr = sr > 0 ? sr : 48000;
        byte[] tmp = new byte[len * 2];
        for (int i = 0; i < len; i++) {
          short v = s[off + i];
          tmp[i * 2] = (byte) (v & 0xFF);
          tmp[i * 2 + 1] = (byte) ((v >> 8) & 0xFF);
        }
        captureFos.write(tmp);
        captureSamples += len;
      } catch (Throwable ignored) {}
    }
  }

  public static void appendPcmBytes(byte[] b, int off, int len, int sr) {
    if (!capturing || b == null || len < 2) return;
    synchronized (CAP_LOCK) {
      if (!capturing || captureFos == null || captureSamples >= MAX_CAPTURE_SAMPLES) return;
      try {
        captureSr = sr > 0 ? sr : 48000;
        captureFos.write(b, off, len);
        captureSamples += len / 2;
      } catch (Throwable ignored) {}
    }
  }

  // ===== POST-RECORDING VOICE MESSAGE CONVERSION HOOK =====

  public static File processAfterJoin(int account, File joinedOgg, MediaController mc, int encodeSr) {
    final int mode = DrgPluginManager.getVoiceMode(account);
    File rawFile;
    int inSr;
    synchronized (CAP_LOCK) {
      capturing = false;
      rawFile = captureFile;
      inSr = captureSr > 0 ? captureSr : (encodeSr > 0 ? encodeSr : 48000);
      closeCaptureLocked(false);
    }
    if (joinedOgg == null || mode <= 0 || !isInstalled() || rawFile == null || !rawFile.exists()) {
      if (rawFile != null) rawFile.delete();
      return joinedOgg;
    }
    long rawBytes = rawFile.length();
    int totalSamples = (int) (rawBytes / 2);
    if (totalSamples < (int) (inSr * 0.4f)) {
      rawFile.delete();
      return joinedOgg;
    }

    final AtomicBoolean cancelFlag = new AtomicBoolean(false);
    cancelCurrentRun = false;
    boolean completedOk = false;
    final String vTitle = DrgLang.get("vai_processing");
    DrgVoiceProgress.show(ApplicationLoader.applicationContext, vTitle, DrgLang.get("vai_stage_prep"), () -> {
      cancelCurrentRun = true;
      cancelFlag.set(true);
    });
    DrgVoiceProgress.update(4, 12, DrgLang.get("vai_stage_prep"));

    try {
      short[] inPcm = readPcmFile(rawFile, totalSamples);
      rawFile.delete();
      if (inPcm == null || inPcm.length == 0 || cancelCurrentRun) {
        return joinedOgg;
      }

      DrgRvcEngine.ConvertedAudio conv = DrgRvcEngine.convert(inPcm, inSr, mode, cancelFlag);
      if (cancelCurrentRun) return joinedOgg;
      if (conv == null || conv.samples == null || conv.samples.length < 1000) {
        FileLog.e("DrgVoiceAI: RVC v2 returned empty/short");
        DrgPluginManager.H.post(() -> {
          try { Toast.makeText(ApplicationLoader.applicationContext, "AI voice: empty output", Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
        });
        return joinedOgg;
      }

      float[] polished = finalizeSamples(conv.samples, conv.sampleRate, mode);

      DrgVoiceProgress.update(92, 99, DrgLang.get("vai_stage_enc"));
      int outSr = encodeSr > 0 ? encodeSr : 48000;
      short[] outPcm = resampleFloatToShort(polished, conv.sampleRate, outSr);
      if (outPcm == null || outPcm.length == 0 || cancelCurrentRun) return joinedOgg;

      File tmpOgg = new File(joinedOgg.getParentFile(), joinedOgg.getName() + ".ai.ogg");
      if (tmpOgg.exists()) tmpOgg.delete();
      boolean encoded = mc.drgEncodePcmToOgg(outPcm, outSr, tmpOgg);
      if (encoded && tmpOgg.exists() && tmpOgg.length() > 100) {
        completedOk = true;
        DrgVoiceProgress.completeAndDismiss();
        if (joinedOgg.exists()) joinedOgg.delete();
        if (tmpOgg.renameTo(joinedOgg)) {
          return joinedOgg;
        }
        return tmpOgg;
      }
      FileLog.e("DrgVoiceAI: drgEncodePcmToOgg failed");
      DrgPluginManager.H.post(() -> {
        try { Toast.makeText(ApplicationLoader.applicationContext, "AI voice: encode failed", Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
      });
      tmpOgg.delete();
    } catch (Throwable t) {
      FileLog.e("DrgVoiceAI: processAfterJoin failed", t);
      String detail = t.getMessage();
      if (detail != null && detail.length() > 140) detail = detail.substring(0, 140);
      final String errMsg = "AI err: " + t.getClass().getSimpleName() + (detail != null ? (" - " + detail) : "");
      DrgPluginManager.H.post(() -> {
        try { Toast.makeText(ApplicationLoader.applicationContext, errMsg, Toast.LENGTH_LONG).show(); } catch (Throwable ignored) {}
      });
    } finally {
      if (!completedOk) DrgVoiceProgress.dismiss();
    }
    return joinedOgg;
  }

  private static short[] readPcmFile(File f, int maxSamples) {
    try (FileInputStream fis = new FileInputStream(f)) {
      byte[] raw = new byte[maxSamples * 2];
      int off = 0, n;
      while (off < raw.length && (n = fis.read(raw, off, raw.length - off)) > 0) {
        off += n;
      }
      int cnt = off / 2;
      short[] out = new short[cnt];
      ByteBuffer.wrap(raw, 0, cnt * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out);
      return out;
    } catch (Throwable ignored) {
      return null;
    }
  }

  // ===== VERIFIED STUDIO POST-POLISH FOR ALL 12 CHATTERBOX 24 kHz PRESETS =====

  private static float[] finalizeSamples(float[] samples, int sr, int mode) {
    normalizeSoftLimit(samples);
    float[] y = applyRolePostPolish(samples, sr, mode);
    normalizeSoftLimit(y);
    return y;
  }

  private static final class SimpleBq {
    double b0=1,b1=0,b2=0,a1=0,a2=0,x1=0,x2=0,y1=0,y2=0;
    void setHPF(double fs,double fc,double q){double w0=2*Math.PI*Math.min(fc,fs*0.42)/fs,cs=Math.cos(w0),al=Math.sin(w0)/(2*q),a0=1+al;b0=((1+cs)/2)/a0;b1=(-(1+cs))/a0;b2=b0;a1=(-2*cs)/a0;a2=(1-al)/a0;}
    void setLPF(double fs,double fc,double q){double w0=2*Math.PI*Math.min(fc,fs*0.45)/fs,cs=Math.cos(w0),al=Math.sin(w0)/(2*q),a0=1+al;b0=((1-cs)/2)/a0;b1=(1-cs)/a0;b2=b0;a1=(-2*cs)/a0;a2=(1-al)/a0;}
    void setPeak(double fs,double fc,double q,double db){double A=Math.pow(10,db/40),w0=2*Math.PI*Math.min(fc,fs*0.44)/fs,cs=Math.cos(w0),al=Math.sin(w0)/(2*q),a0=1+al/A;b0=(1+al*A)/a0;b1=(-2*cs)/a0;b2=(1-al*A)/a0;a1=b1;a2=(1-al/A)/a0;}
    void apply(float[] y){for(int i=0;i<y.length;i++){double x=y[i];double v=b0*x+b1*x1+b2*x2-a1*y1-a2*y2;x2=x1;x1=x;y2=y1;y1=v;y[i]=(float)v;}}
  }

  private static float[] applyRolePostPolish(float[] y, int sr, int mode) {
    SimpleBq b1 = new SimpleBq(), b2 = new SimpleBq(), b3 = new SimpleBq(), b4 = new SimpleBq();
    if (mode == 1) { // Soft Female (pure 24 kHz Chatterbox VC)
      b1.setHPF(sr, 75, 0.70); b1.apply(y);
    } else if (mode == 2) { // Velvet Female (40 kHz RVC v2 + warm studio velvet EQ)
      b1.setHPF(sr, 68, 0.70); b1.apply(y);
      b2.setPeak(sr, 215, 0.85, 2.2); b2.apply(y);
      b3.setPeak(sr, 3300, 1.00, -1.5); b3.apply(y);
    } else if (mode == 3) { // Soft Male (pure 24 kHz Chatterbox VC)
      b1.setHPF(sr, 68, 0.70); b1.apply(y);
    } else if (mode == 4) { // Deep Male (pure 24 kHz Chatterbox VC + warm baritone body)
      b1.setHPF(sr, 52, 0.70); b1.apply(y);
      b2.setPeak(sr, 115, 0.85, 2.2); b2.apply(y);
    } else if (mode == 5) { // Robotic (verified crisp vocoder + metallic comb resonator)
      b1.setHPF(sr, 220, 0.85); b1.apply(y);
      b2.setLPF(sr, 3800, 0.85); b2.apply(y);
      int comb = Math.max(64, (int) (sr * 0.011f));
      float[] copy = Arrays.copyOf(y, y.length);
      double p1 = 0, p2 = 0;
      for (int i = 0; i < y.length; i++) {
        p1 += 2 * Math.PI * 56.0 / sr;
        p2 += 2 * Math.PI * 112.0 / sr;
        float s = copy[i];
        if (i >= comb) s = s * 0.72f + copy[i - comb] * 0.42f;
        y[i] = s * (float) (0.62 + 0.42 * Math.sin(p1) + 0.16 * Math.cos(p2));
      }
    } else if (mode == 6) { // Child (pure 24 kHz Chatterbox VC child voice)
      b1.setHPF(sr, 110, 0.70); b1.apply(y);
    } else if (mode == 7) { // Studio Radio (FM broadcast proximity + presence + warm saturation)
      b1.setHPF(sr, 58, 0.75); b1.apply(y);
      b2.setPeak(sr, 105, 0.85, 5.0); b2.apply(y);
      b3.setPeak(sr, 450, 1.1, -2.2); b3.apply(y);
      b4.setPeak(sr, 3800, 1.0, 2.8); b4.apply(y);
      for (int i = 0; i < y.length; i++) {
        y[i] = (float) Math.tanh(y[i] * 1.65f) * 0.90f;
      }
    } else if (mode == 8) { // Mickey Mouse (48 kHz RVC v2 child @ 315 Hz + bright cartoon nasal formant)
      b1.setHPF(sr, 210, 0.72); b1.apply(y);
      b2.setPeak(sr, 1450, 1.25, 3.8); b2.apply(y);
      b3.setPeak(sr, 3100, 1.10, 2.2); b3.apply(y);
    } else if (mode == 9) { // Demon (40 kHz RVC v2 deep bass @ 72 Hz + dark growl + cavern echo)
      b1.setHPF(sr, 45, 0.70); b1.apply(y);
      b2.setPeak(sr, 85, 0.85, 5.5); b2.apply(y);
      b3.setLPF(sr, 2800, 0.80); b3.apply(y);
      int echoD = Math.max(128, (int) (sr * 0.065f));
      float[] src = Arrays.copyOf(y, y.length);
      double p = 0;
      for (int i = 0; i < y.length; i++) {
        p += 2 * Math.PI * 26.0 / sr;
        float s = src[i] * (float) (0.85 + 0.25 * Math.sin(p));
        if (i >= echoD) s += src[i - echoD] * 0.34f;
        y[i] = (float) Math.tanh(s * 1.50f) * 0.92f;
      }
    } else if (mode == 10) { // Walkie-Talkie (authentic narrow-band radio + subtle static)
      b1.setHPF(sr, 480, 1.15); b1.apply(y);
      b2.setPeak(sr, 1400, 1.5, 5.5); b2.apply(y);
      b3.setLPF(sr, 2450, 1.15); b3.apply(y);
      Random rnd = new Random(13);
      for (int i = 0; i < y.length; i++) {
        float s = y[i];
        float gate = Math.min(1.0f, Math.abs(s) * 10.0f);
        float staticNoise = (rnd.nextFloat() * 2f - 1f) * 0.028f * gate;
        y[i] = (float) Math.tanh(s * 3.2f) * 0.74f + staticNoise;
      }
    } else if (mode == 11) { // Anime (pure 24 kHz Chatterbox VC anime voice)
      b1.setHPF(sr, 110, 0.70); b1.apply(y);
    } else if (mode == 12) { // Armor Pierced (tank commander intercom + engine rumble)
      b1.setHPF(sr, 400, 1.10); b1.apply(y);
      b2.setPeak(sr, 1200, 1.6, 5.5); b2.apply(y);
      b3.setLPF(sr, 2350, 1.15); b3.apply(y);
      Random rnd = new Random(42);
      double p = 0;
      for (int i = 0; i < y.length; i++) {
        float s = y[i];
        p += 2 * Math.PI * 74.0 / sr;
        float gate = Math.min(1.0f, Math.abs(s) * 9.0f);
        float noise = (rnd.nextFloat() * 2f - 1f) * 0.036f * gate + (float) Math.sin(p) * 0.030f * gate;
        y[i] = (float) Math.tanh(s * 3.4f + 0.06f) * 0.72f + noise;
      }
    }
    return y;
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

  private static float[] pitchShiftCubicWsola(float[] in, float pitch, int sr) {
    int n = in.length;
    int hop = Math.max(256, (int) (sr * 0.016f));
    int win = hop * 2;
    if (n <= win + 8) return in;
    int search = hop / 2;
    float[] hw = new float[win];
    for (int i = 0; i < win; i++) hw[i] = (float) (0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / win));
    float[] out = new float[n];
    float[] norm = new float[n];
    float[] prev = new float[hop];
    boolean hasPrev = false;

    for (int pos = 0; pos + win < n; pos += hop) {
      int best = pos;
      if (hasPrev) {
        double bestSc = -1e18;
        int minD = Math.max(-search, -pos);
        int maxD = Math.min(search, n - 1 - pos - (int) Math.ceil(win * pitch));
        for (int d = minD; d <= maxD; d += 4) {
          double num = 0.0, den = 1e-9;
          for (int k = 0; k < hop; k += 4) {
            float a = prev[k];
            float b = cubicAt(in, pos + d + k * (double) pitch);
            num += a * b;
            den += b * b;
          }
          double sc = num / Math.sqrt(den);
          if (sc > bestSc) { bestSc = sc; best = pos + d; }
        }
      }
      for (int k = 0; k < win; k++) {
        float s = cubicAt(in, best + k * (double) pitch);
        if (k >= hop) prev[k - hop] = s;
        float w = hw[k];
        out[pos + k] += s * w;
        norm[pos + k] += w;
      }
      hasPrev = true;
    }
    for (int i = 0; i < n; i++) {
      out[i] = norm[i] > 1e-4f ? (out[i] / norm[i]) : in[i];
    }
    return out;
  }

  private static short[] resampleFloatToShort(float[] in, int inSr, int outSr) {
    int outLen = Math.max(1, (int) Math.round((double) in.length * outSr / inSr));
    short[] out = new short[outLen];
    double ratio = (double) inSr / outSr;
    for (int i = 0; i < outLen; i++) {
      float v = (inSr == outSr) ? in[i] : cubicAt(in, i * ratio);
      int s = Math.round(v * 32767.0f);
      out[i] = (short) Math.max(-32768, Math.min(32767, s));
    }
    return out;
  }

  private static void normalizeSoftLimit(float[] y) {
    if (y == null || y.length == 0) return;
    double sumSq = 0.0;
    int active = 0;
    for (float v : y) {
      float a = Math.abs(v);
      if (a > 0.010f) {
        sumSq += v * v;
        active++;
      }
    }
    float rms = (active > 32) ? (float) Math.sqrt(sumSq / active) : 0.04f;
    float targetRms = 0.19f;
    float gain = Math.max(0.5f, Math.min(8.0f, targetRms / Math.max(0.008f, rms)));
    for (int i = 0; i < y.length; i++) {
      float s = y[i] * gain;
      y[i] = (float) Math.tanh(s * 0.92f) * 0.95f;
    }
  }
}
