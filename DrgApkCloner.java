package org.telegram.messenger;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import com.android.apksig.ApkSigner;
import org.json.JSONObject;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * On-device APK cloner & re-packager:
 * - Rewrites binary AndroidManifest.xml (package, authorities, permissions, app label)
 * - Rewrites resources.arsc (app label strings + resolves icon resource IDs even under shrinkResources)
 * - Replaces launcher / adaptive icons with user's gallery bitmap
 * - Embeds clone seed config, icon, and persistent self-signed RSA-2048 key inside assets/
 * - Aligns resources.arsc (4B) and uncompressed .so libs (16KB) and signs with official Google apksig (v1+v2+v3)
 */
public class DrgApkCloner {
  public static final String ASSET_SEED = "assets/drg_clone_seed.json";
  public static final String ASSET_KEY = "assets/drg_clone_key.bin";
  public static final String ASSET_ICON = "assets/drg_clone_icon.png";

  public interface ProgressCb {
    void onProgress(int pct, String stage);
  }

  public static final class CloneConfig {
    public String newPackageName;
    public String customName;
    public String pinHash;
    public boolean notifAllowed;
    public boolean clearCacheOnExit;
    public byte[] iconPng256;
    public byte[] keyBundleBytes; // [u32 privLen][privPKCS8][u32 certLen][certDER]
  }

  public static String generateClonePackageName() {
    byte[] b = new byte[4];
    new SecureRandom().nextBytes(b);
    StringBuilder sb = new StringBuilder("com.drg.c");
    for (byte x : b) sb.append(String.format(Locale.US, "%02x", x & 0xFF));
    return sb.toString();
  }

  public static byte[] generateKeyBundle() throws Exception {
    KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
    kpg.initialize(2048, new SecureRandom());
    KeyPair kp = kpg.generateKeyPair();
    byte[] certDer = buildSelfSignedX509(kp, "CloneApp");
    byte[] privDer = kp.getPrivate().getEncoded();
    ByteArrayOutputStream bos = new ByteArrayOutputStream();
    DataOutputStream dos = new DataOutputStream(bos);
    dos.writeInt(privDer.length);
    dos.write(privDer);
    dos.writeInt(certDer.length);
    dos.write(certDer);
    dos.flush();
    return bos.toByteArray();
  }

  private static PrivateKey loadPrivateKey(byte[] bundle) throws Exception {
    DataInputStream dis = new DataInputStream(new ByteArrayInputStream(bundle));
    int privLen = dis.readInt();
    byte[] priv = new byte[privLen];
    dis.readFully(priv);
    return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(priv));
  }

  private static X509Certificate loadCert(byte[] bundle) throws Exception {
    DataInputStream dis = new DataInputStream(new ByteArrayInputStream(bundle));
    int privLen = dis.readInt();
    if (dis.skipBytes(privLen) != privLen) throw new IllegalStateException("short key");
    int certLen = dis.readInt();
    byte[] cert = new byte[certLen];
    dis.readFully(cert);
    return (X509Certificate) CertificateFactory.getInstance("X.509")
        .generateCertificate(new ByteArrayInputStream(cert));
  }

  public static void cloneApk(final File inputApk, final File outputSignedApk, final CloneConfig cfg, final ProgressCb cb) throws Exception {
    if (cb != null) cb.onProgress(5, DrgLang.get("dg_cl_step_read"));
    if (cfg.keyBundleBytes == null || cfg.keyBundleBytes.length == 0) {
      cfg.keyBundleBytes = generateKeyBundle();
    }

    File unsignedTmp = new File(outputSignedApk.getParentFile(), outputSignedApk.getName() + ".unsigned.tmp");
    if (unsignedTmp.exists()) unsignedTmp.delete();
    if (outputSignedApk.exists()) outputSignedApk.delete();

    final Bitmap userBmp = cfg.iconPng256 != null
        ? BitmapFactory.decodeByteArray(cfg.iconPng256, 0, cfg.iconPng256.length)
        : null;
    final int edgeColor = computeDominantEdgeColor(userBmp);
    final byte[] adaptiveFgPng = userBmp != null ? makeAdaptiveForegroundPng(userBmp, 432) : null;
    final byte[] solidBgPng = makeSolidColorPng(edgeColor, 432);
    final byte[] blankSplashPng = makeTransparentPng(16);

    try (ZipFile zf = new ZipFile(inputApk)) {
      ZipEntry manifestEntry = zf.getEntry("AndroidManifest.xml");
      if (manifestEntry == null) throw new IllegalStateException("AndroidManifest.xml missing");
      byte[] rawManifest = readEntryBytes(zf, manifestEntry);

      ZipEntry arscEntry = zf.getEntry("resources.arsc");
      byte[] rawArsc = arscEntry != null ? readEntryBytes(zf, arscEntry) : null;

      if (cb != null) cb.onProgress(15, DrgLang.get("dg_cl_step_manifest"));

      // 1. Parse manifest: discover old package name & icon resource IDs
      AxmlInfo axmlInfo = parseAxmlInfo(rawManifest);
      String oldPkg = axmlInfo.packageName;
      if (oldPkg == null || oldPkg.isEmpty()) {
        throw new IllegalStateException("Cannot detect package name in APK");
      }

      // 2. Rewrite AndroidManifest.xml string pool
      byte[] newManifest = rewriteAxml(rawManifest, oldPkg, cfg.newPackageName, cfg.customName);

      // 3. Parse resources.arsc, resolve icon paths (including adaptive-icon XML children), and rewrite app name
      Set<String> iconPngTargets = new HashSet<>();
      Set<String> adaptiveFgTargets = new HashSet<>();
      Set<String> adaptiveBgTargets = new HashSet<>();
      Set<String> splashPngTargets = new HashSet<>();
      byte[] newArsc = rawArsc;
      if (rawArsc != null) {
        Map<Integer, List<String>> resIdToPaths = resolveResourcePaths(rawArsc, axmlInfo.iconResIds);
        // Resolve drg_splash_round even when shrinkResources obfuscates filenames!
        Set<Integer> splashIds = resolveResIdsByKeyName(rawArsc, "drg_splash_round");
        if (!splashIds.isEmpty()) {
          Map<Integer, List<String>> spMap = resolveResourcePaths(rawArsc, splashIds);
          for (List<String> ps : spMap.values()) {
            for (String p : ps) if (isImagePath(p)) splashPngTargets.add(p);
          }
        }
        Set<Integer> childFgIds = new HashSet<>();
        Set<Integer> childBgIds = new HashSet<>();
        for (List<String> paths : resIdToPaths.values()) {
          for (String p : paths) {
            if (p.endsWith(".xml")) {
              ZipEntry ze = zf.getEntry(p);
              if (ze != null) {
                byte[] xmlBytes = readEntryBytes(zf, ze);
                extractAdaptiveIconChildren(xmlBytes, childFgIds, childBgIds);
              }
            } else if (isImagePath(p)) {
              iconPngTargets.add(p);
            }
          }
        }
        if (!childFgIds.isEmpty()) {
          Map<Integer, List<String>> fgMap = resolveResourcePaths(rawArsc, childFgIds);
          for (List<String> ps : fgMap.values()) {
            for (String p : ps) if (isImagePath(p)) adaptiveFgTargets.add(p);
          }
        }
        if (!childBgIds.isEmpty()) {
          Map<Integer, List<String>> bgMap = resolveResourcePaths(rawArsc, childBgIds);
          for (List<String> ps : bgMap.values()) {
            for (String p : ps) if (isImagePath(p)) adaptiveBgTargets.add(p);
          }
        }
        newArsc = rewriteArscStrings(rawArsc, cfg.customName);
      }

      // Fallback match by known resource filenames
      Enumeration<? extends ZipEntry> scan = zf.entries();
      while (scan.hasMoreElements()) {
        ZipEntry e = scan.nextElement();
        String n = e.getName();
        if (!isImagePath(n)) continue;
        String base = n.toLowerCase(Locale.US);
        if (base.contains("drg_splash_round") || base.contains("tg_splash")) {
          splashPngTargets.add(n);
        } else if (base.contains("drg_ic_") || base.contains("drg_calc_ic") || base.contains("ic_launcher")) {
          iconPngTargets.add(n);
        } else if (base.contains("drg_fg_") || base.contains("foreground_sa")) {
          adaptiveFgTargets.add(n);
        } else if (base.contains("drg_bg_black")) {
          adaptiveBgTargets.add(n);
        }
      }

      // Avoid double-targeting same path
      iconPngTargets.removeAll(adaptiveFgTargets);
      iconPngTargets.removeAll(adaptiveBgTargets);
      iconPngTargets.removeAll(splashPngTargets);

      // 4. Prepare embedded clone seed JSON
      JSONObject seed = new JSONObject();
      seed.put("pkg", cfg.newPackageName);
      seed.put("name", cfg.customName);
      seed.put("pin_hash", cfg.pinHash);
      seed.put("notif_allowed", cfg.notifAllowed);
      seed.put("clear_cache_exit", cfg.clearCacheOnExit);
      seed.put("is_clone", true);
      byte[] seedBytes = seed.toString().getBytes(StandardCharsets.UTF_8);

      if (cb != null) cb.onProgress(25, DrgLang.get("dg_cl_step_pack"));

      // 5. Count entries for progress reporting and write EXACTLY-aligned unsigned APK
      int totalEntries = zf.size();
      int done = 0;
      byte[] buf = new byte[65536];

      final CountingOutputStream cos = new CountingOutputStream(new BufferedOutputStream(new FileOutputStream(unsignedTmp), 65536));
      try (ZipOutputStream zos = new ZipOutputStream(cos)) {
        Enumeration<? extends ZipEntry> en = zf.entries();
        while (en.hasMoreElements()) {
          ZipEntry orig = en.nextElement();
          String name = orig.getName();
          done++;
          if (done % 40 == 0 && cb != null) {
            int p = 25 + (int) (50f * done / Math.max(1, totalEntries));
            cb.onProgress(Math.min(75, p), DrgLang.get("dg_cl_step_pack"));
          }

          // Skip old signatures & old clone seeds
          if (isOldSignatureEntry(name)) continue;
          if (ASSET_SEED.equals(name) || ASSET_KEY.equals(name) || ASSET_ICON.equals(name)) continue;

          byte[] overrideBytes = null;
          boolean forceStored = false;
          int align = 1;

          if ("AndroidManifest.xml".equals(name)) {
            overrideBytes = newManifest;
          } else if ("resources.arsc".equals(name)) {
            overrideBytes = newArsc;
            forceStored = true;
            align = 4;
          } else if (splashPngTargets.contains(name)) {
            overrideBytes = blankSplashPng;
          } else if (userBmp != null && adaptiveFgTargets.contains(name)) {
            overrideBytes = adaptiveFgPng;
          } else if (userBmp != null && adaptiveBgTargets.contains(name)) {
            overrideBytes = solidBgPng;
          } else if (userBmp != null && iconPngTargets.contains(name)) {
            byte[] origImg = readEntryBytes(zf, orig);
            overrideBytes = renderIconMatchingSize(userBmp, origImg);
          }

          if (overrideBytes != null) {
            boolean stored = forceStored || orig.getMethod() == ZipEntry.STORED;
            if (stored && align == 1) align = 4;
            writeEntryWithAlign(zos, cos, name, overrideBytes, stored, align);
          } else {
            boolean isUncompSo = orig.getMethod() == ZipEntry.STORED && name.startsWith("lib/") && name.endsWith(".so");
            if (orig.getMethod() == ZipEntry.STORED) {
              align = isUncompSo ? 16384 : 4;
              byte[] data = readEntryBytes(zf, orig);
              writeEntryWithAlign(zos, cos, name, data, true, align);
            } else {
              ZipEntry out = new ZipEntry(name);
              out.setMethod(ZipEntry.DEFLATED);
              out.setTime(0L);
              zos.putNextEntry(out);
              try (InputStream is = zf.getInputStream(orig)) {
                int r;
                while ((r = is.read(buf)) != -1) zos.write(buf, 0, r);
              }
              zos.closeEntry();
            }
          }
        }
        // Inject seed JSON, persistent key, and gallery icon
        writeEntryWithAlign(zos, cos, ASSET_SEED, seedBytes, false, 1);
        writeEntryWithAlign(zos, cos, ASSET_KEY, cfg.keyBundleBytes, false, 1);
        if (cfg.iconPng256 != null) {
          writeEntryWithAlign(zos, cos, ASSET_ICON, cfg.iconPng256, true, 4);
        }
      }
    }

    if (cb != null) cb.onProgress(82, DrgLang.get("dg_cl_step_sign"));

    PrivateKey privKey = loadPrivateKey(cfg.keyBundleBytes);
    X509Certificate cert = loadCert(cfg.keyBundleBytes);
    ApkSigner.SignerConfig sc = new ApkSigner.SignerConfig.Builder(
        "drgclone",
        privKey,
        Collections.singletonList(cert)
    ).build();
    new ApkSigner.Builder(Collections.singletonList(sc))
        .setInputApk(unsignedTmp)
        .setOutputApk(outputSignedApk)
        .setV1SigningEnabled(true)
        .setV2SigningEnabled(true)
        .setV3SigningEnabled(true)
        .setMinSdkVersion(23)
        .build()
        .sign();

    try { unsignedTmp.delete(); } catch (Throwable ignored) {}
    if (cb != null) cb.onProgress(100, DrgLang.get("dg_cl_done"));
  }

  public static void repackForUpdate(Context ctx, File downloadedApk, File outputApk, ProgressCb cb) throws Exception {
    CloneConfig cfg = DrgDisguise.buildCurrentCloneConfig(ctx);
    if (cfg == null) throw new IllegalStateException("Clone config missing");
    cloneApk(downloadedApk, outputApk, cfg, cb);
  }

  // ==================== ALIGNED ZIP HELPER ====================

  private static boolean isOldSignatureEntry(String name) {
    if (!name.startsWith("META-INF/")) return false;
    String up = name.toUpperCase(Locale.US);
    return up.equals("META-INF/MANIFEST.MF")
        || up.endsWith(".SF")
        || up.endsWith(".RSA")
        || up.endsWith(".DSA")
        || up.endsWith(".EC")
        || up.startsWith("META-INF/SIG-");
  }

  private static boolean isImagePath(String name) {
    String lo = name.toLowerCase(Locale.US);
    return lo.endsWith(".png") || lo.endsWith(".webp");
  }

  private static final class CountingOutputStream extends FilterOutputStream {
    long count = 0L;
    CountingOutputStream(java.io.OutputStream out) { super(out); }
    @Override public void write(int b) throws IOException { out.write(b); count++; }
    @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); count += len; }
  }

  private static void writeEntryWithAlign(ZipOutputStream zos, CountingOutputStream cos, String name, byte[] data, boolean stored, int align) throws Exception {
    ZipEntry e = new ZipEntry(name);
    e.setTime(0L);
    if (stored) {
      zos.flush();
      e.setMethod(ZipEntry.STORED);
      e.setSize(data.length);
      e.setCompressedSize(data.length);
      CRC32 crc = new CRC32();
      crc.update(data);
      e.setCrc(crc.getValue());
      if (align > 1) {
        int nameBytes = name.getBytes(StandardCharsets.UTF_8).length;
        long dataStart = cos.count + 30L + nameBytes;
        int rem = (int) (dataStart % align);
        if (rem != 0) {
          e.setExtra(new byte[align - rem]);
        }
      }
      zos.putNextEntry(e);
      zos.write(data);
      zos.closeEntry();
    } else {
      e.setMethod(ZipEntry.DEFLATED);
      zos.putNextEntry(e);
      zos.write(data);
      zos.closeEntry();
    }
  }

  private static byte[] readEntryBytes(ZipFile zf, ZipEntry e) throws Exception {
    try (InputStream is = zf.getInputStream(e); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
      byte[] buf = new byte[16384];
      int r;
      while ((r = is.read(buf)) != -1) bos.write(buf, 0, r);
      return bos.toByteArray();
    }
  }

  // ==================== ICON RENDERING HELPERS ====================

  private static int computeDominantEdgeColor(Bitmap bmp) {
    if (bmp == null) return 0xFF0A0A0C;
    int w = bmp.getWidth(), h = bmp.getHeight();
    long r = 0, g = 0, b = 0, n = 0;
    for (int x = 0; x < w; x += Math.max(1, w / 16)) {
      int c1 = bmp.getPixel(x, 0);
      int c2 = bmp.getPixel(x, h - 1);
      if (Color.alpha(c1) > 128) { r += Color.red(c1); g += Color.green(c1); b += Color.blue(c1); n++; }
      if (Color.alpha(c2) > 128) { r += Color.red(c2); g += Color.green(c2); b += Color.blue(c2); n++; }
    }
    if (n == 0) return 0xFF0A0A0C;
    return Color.rgb((int) (r / n), (int) (g / n), (int) (b / n));
  }

  private static byte[] makeAdaptiveForegroundPng(Bitmap userBmp, int canvasSize) {
    Bitmap out = Bitmap.createBitmap(canvasSize, canvasSize, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(out);
    int inner = Math.round(canvasSize * 0.66f);
    int pad = (canvasSize - inner) / 2;
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    c.drawBitmap(userBmp, null, new Rect(pad, pad, pad + inner, pad + inner), p);
    ByteArrayOutputStream bos = new ByteArrayOutputStream();
    out.compress(Bitmap.CompressFormat.PNG, 100, bos);
    return bos.toByteArray();
  }

  private static byte[] makeSolidColorPng(int color, int size) {
    Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
    out.eraseColor(color | 0xFF000000);
    ByteArrayOutputStream bos = new ByteArrayOutputStream();
    out.compress(Bitmap.CompressFormat.PNG, 100, bos);
    return bos.toByteArray();
  }

  private static byte[] makeTransparentPng(int size) {
    Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
    out.eraseColor(0x00000000);
    ByteArrayOutputStream bos = new ByteArrayOutputStream();
    out.compress(Bitmap.CompressFormat.PNG, 100, bos);
    return bos.toByteArray();
  }

  private static byte[] renderIconMatchingSize(Bitmap userBmp, byte[] origImg) {
    int tw = 192, th = 192;
    try {
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      BitmapFactory.decodeByteArray(origImg, 0, origImg.length, o);
      if (o.outWidth > 0 && o.outHeight > 0) {
        tw = o.outWidth;
        th = o.outHeight;
      }
    } catch (Throwable ignored) {}
    Bitmap out = Bitmap.createScaledBitmap(userBmp, tw, th, true);
    ByteArrayOutputStream bos = new ByteArrayOutputStream();
    out.compress(Bitmap.CompressFormat.PNG, 100, bos);
    return bos.toByteArray();
  }

  // ==================== BINARY AXML PARSER & REWRITER ====================

  private static final class AxmlInfo {
    String packageName = "";
    Set<Integer> iconResIds = new HashSet<>();
  }

  private static AxmlInfo parseAxmlInfo(byte[] axml) {
    AxmlInfo info = new AxmlInfo();
    ByteBuffer bb = ByteBuffer.wrap(axml).order(ByteOrder.LITTLE_ENDIAN);
    if (axml.length < 8) return info;
    int pos = 8;
    String[] strings = new String[0];
    while (pos + 8 <= axml.length) {
      int type = bb.getShort(pos) & 0xFFFF;
      int hdrSize = bb.getShort(pos + 2) & 0xFFFF;
      int chunkSize = bb.getInt(pos + 4);
      if (chunkSize <= 0 || pos + chunkSize > axml.length) break;

      if (type == 0x0001) {
        strings = readStringPoolStrings(axml, pos);
      } else if (type == 0x0102 && pos + hdrSize + 20 <= axml.length) {
        // RES_XML_START_ELEMENT_TYPE
        int nameIdx = bb.getInt(pos + hdrSize + 4);
        int attrStart = bb.getShort(pos + hdrSize + 8) & 0xFFFF;
        int attrSize = bb.getShort(pos + hdrSize + 10) & 0xFFFF;
        int attrCount = bb.getShort(pos + hdrSize + 12) & 0xFFFF;
        String tagName = (nameIdx >= 0 && nameIdx < strings.length) ? strings[nameIdx] : "";
        int attrPos = pos + hdrSize + attrStart;
        for (int i = 0; i < attrCount && attrPos + 20 <= pos + chunkSize; i++, attrPos += attrSize) {
          int aNameIdx = bb.getInt(attrPos + 4);
          int rawValIdx = bb.getInt(attrPos + 8);
          int valType = bb.get(attrPos + 15) & 0xFF;
          int valData = bb.getInt(attrPos + 16);
          String aName = (aNameIdx >= 0 && aNameIdx < strings.length) ? strings[aNameIdx] : "";
          if ("manifest".equals(tagName) && "package".equals(aName)) {
            if (rawValIdx >= 0 && rawValIdx < strings.length) info.packageName = strings[rawValIdx];
            else if (valType == 0x03 && valData >= 0 && valData < strings.length) info.packageName = strings[valData];
          } else if (("application".equals(tagName) || "activity".equals(tagName) || "activity-alias".equals(tagName))
              && ("icon".equals(aName) || "roundIcon".equals(aName))) {
            if (valType == 0x01 && valData != 0) info.iconResIds.add(valData);
          }
        }
      }
      pos += chunkSize;
    }
    return info;
  }

  private static void extractAdaptiveIconChildren(byte[] xml, Set<Integer> fgIds, Set<Integer> bgIds) {
    ByteBuffer bb = ByteBuffer.wrap(xml).order(ByteOrder.LITTLE_ENDIAN);
    if (xml.length < 8) return;
    int pos = 8;
    String[] strings = new String[0];
    while (pos + 8 <= xml.length) {
      int type = bb.getShort(pos) & 0xFFFF;
      int hdrSize = bb.getShort(pos + 2) & 0xFFFF;
      int chunkSize = bb.getInt(pos + 4);
      if (chunkSize <= 0 || pos + chunkSize > xml.length) break;
      if (type == 0x0001) {
        strings = readStringPoolStrings(xml, pos);
      } else if (type == 0x0102 && pos + hdrSize + 20 <= xml.length) {
        int nameIdx = bb.getInt(pos + hdrSize + 4);
        int attrStart = bb.getShort(pos + hdrSize + 8) & 0xFFFF;
        int attrSize = bb.getShort(pos + hdrSize + 10) & 0xFFFF;
        int attrCount = bb.getShort(pos + hdrSize + 12) & 0xFFFF;
        String tagName = (nameIdx >= 0 && nameIdx < strings.length) ? strings[nameIdx] : "";
        boolean isFg = "foreground".equals(tagName) || "monochrome".equals(tagName);
        boolean isBg = "background".equals(tagName);
        if (isFg || isBg) {
          int attrPos = pos + hdrSize + attrStart;
          for (int i = 0; i < attrCount && attrPos + 20 <= pos + chunkSize; i++, attrPos += attrSize) {
            int valType = bb.get(attrPos + 15) & 0xFF;
            int valData = bb.getInt(attrPos + 16);
            if (valType == 0x01 && (valData & 0xFF000000) == 0x7F000000) {
              if (isFg) fgIds.add(valData);
              else bgIds.add(valData);
            }
          }
        }
      }
      pos += chunkSize;
    }
  }

  private static byte[] rewriteAxml(byte[] axml, String oldPkg, String newPkg, String customName) throws Exception {
    ByteBuffer bb = ByteBuffer.wrap(axml).order(ByteOrder.LITTLE_ENDIAN);
    int poolPos = 8;
    int poolType = bb.getShort(poolPos) & 0xFFFF;
    if (poolType != 0x0001) throw new IllegalStateException("AXML missing string pool");
    int oldPoolSize = bb.getInt(poolPos + 4);
    byte[] newPool = rewriteStringPoolChunk(axml, poolPos, s -> {
      if (s == null) return null;
      if (s.equals(oldPkg)) return newPkg;
      if (s.startsWith(oldPkg + ".")) return newPkg + s.substring(oldPkg.length());
      if ("android.app.shortcuts".equals(s)) return "drg.no.shortcuts";
      if ("DrgGram".equals(s) || "DrgGram Beta".equals(s) || "Calculator".equals(s)) return customName;
      return s;
    });
    int newFileSize = axml.length - oldPoolSize + newPool.length;
    ByteArrayOutputStream bos = new ByteArrayOutputStream(newFileSize);
    ByteBuffer hdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
    hdr.putShort((short) 0x0003);
    hdr.putShort((short) 0x0008);
    hdr.putInt(newFileSize);
    bos.write(hdr.array());
    bos.write(newPool);
    bos.write(axml, poolPos + oldPoolSize, axml.length - (poolPos + oldPoolSize));
    return bos.toByteArray();
  }

  // ==================== BINARY RESOURCES.ARSC PARSER & REWRITER ====================

  private static byte[] rewriteArscStrings(byte[] arsc, String customName) throws Exception {
    ByteBuffer bb = ByteBuffer.wrap(arsc).order(ByteOrder.LITTLE_ENDIAN);
    int tableHdrSize = bb.getShort(2) & 0xFFFF;
    int poolPos = tableHdrSize;
    if ((bb.getShort(poolPos) & 0xFFFF) != 0x0001) return arsc;
    int oldPoolSize = bb.getInt(poolPos + 4);
    byte[] newPool = rewriteStringPoolChunk(arsc, poolPos, s -> {
      if (s == null) return null;
      if ("DrgGram".equals(s) || "DrgGram Beta".equals(s)) return customName;
      return s;
    });
    int newFileSize = arsc.length - oldPoolSize + newPool.length;
    ByteArrayOutputStream bos = new ByteArrayOutputStream(newFileSize);
    byte[] hdr = Arrays.copyOf(arsc, tableHdrSize);
    ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN).putInt(4, newFileSize);
    bos.write(hdr);
    bos.write(newPool);
    bos.write(arsc, poolPos + oldPoolSize, arsc.length - (poolPos + oldPoolSize));
    return bos.toByteArray();
  }

  private static Set<Integer> resolveResIdsByKeyName(byte[] arsc, String targetKeyName) {
    Set<Integer> ids = new HashSet<>();
    if (arsc == null || targetKeyName == null || targetKeyName.isEmpty()) return ids;
    ByteBuffer bb = ByteBuffer.wrap(arsc).order(ByteOrder.LITTLE_ENDIAN);
    int tableHdrSize = bb.getShort(2) & 0xFFFF;
    int pos = tableHdrSize;
    while (pos + 8 <= arsc.length) {
      int type = bb.getShort(pos) & 0xFFFF;
      int hdrSize = bb.getShort(pos + 2) & 0xFFFF;
      int chunkSize = bb.getInt(pos + 4);
      if (chunkSize <= 0 || pos + chunkSize > arsc.length) break;
      if (type == 0x0200 && pos + 280 <= arsc.length) {
        int pkgId = bb.getInt(pos + 8);
        int keyStringsOff = bb.getInt(pos + 276);
        String[] keyStrings = (keyStringsOff > 0 && pos + keyStringsOff + 8 <= pos + chunkSize)
            ? readStringPoolStrings(arsc, pos + keyStringsOff)
            : new String[0];
        Set<Integer> keyIdxs = new HashSet<>();
        for (int i = 0; i < keyStrings.length; i++) {
          if (targetKeyName.equals(keyStrings[i])) keyIdxs.add(i);
        }
        if (!keyIdxs.isEmpty()) {
          int subPos = pos + hdrSize;
          int pkgEnd = pos + chunkSize;
          while (subPos + 8 <= pkgEnd) {
            int st = bb.getShort(subPos) & 0xFFFF;
            int sh = bb.getShort(subPos + 2) & 0xFFFF;
            int sc = bb.getInt(subPos + 4);
            if (sc <= 0 || subPos + sc > pkgEnd) break;
            if (st == 0x0201 && subPos + 20 <= pkgEnd) {
              int typeId = bb.get(subPos + 8) & 0xFF;
              int flags = bb.get(subPos + 9) & 0xFF;
              int entryCount = bb.getInt(subPos + 12);
              int entriesStart = bb.getInt(subPos + 16);
              boolean isSparse = (flags & 0x01) != 0;
              boolean isOffset16 = (flags & 0x02) != 0;
              int offsetsPos = subPos + sh;
              int entriesBase = subPos + entriesStart;
              for (int i = 0; i < entryCount; i++) {
                int entryIdx, off;
                if (isSparse) {
                  if (offsetsPos + (i + 1) * 4 > subPos + sc) break;
                  entryIdx = bb.getShort(offsetsPos + i * 4) & 0xFFFF;
                  off = (bb.getShort(offsetsPos + i * 4 + 2) & 0xFFFF) * 4;
                } else {
                  entryIdx = i;
                  if (isOffset16) {
                    if (offsetsPos + (i + 1) * 2 > subPos + sc) break;
                    int raw16 = bb.getShort(offsetsPos + i * 2) & 0xFFFF;
                    if (raw16 == 0xFFFF) continue;
                    off = raw16 * 4;
                  } else {
                    if (offsetsPos + (i + 1) * 4 > subPos + sc) break;
                    off = bb.getInt(offsetsPos + i * 4);
                    if (off == -1) continue;
                  }
                }
                int ep = entriesBase + off;
                if (ep + 8 <= subPos + sc) {
                  int keyIdx = bb.getInt(ep + 4);
                  if (keyIdxs.contains(keyIdx)) {
                    ids.add((pkgId << 24) | (typeId << 16) | entryIdx);
                  }
                }
              }
            }
            subPos += sc;
          }
        }
      }
      pos += chunkSize;
    }
    return ids;
  }

  private static Map<Integer, List<String>> resolveResourcePaths(byte[] arsc, Set<Integer> targetIds) {
    Map<Integer, List<String>> out = new HashMap<>();
    if (targetIds == null || targetIds.isEmpty()) return out;
    ByteBuffer bb = ByteBuffer.wrap(arsc).order(ByteOrder.LITTLE_ENDIAN);
    int tableHdrSize = bb.getShort(2) & 0xFFFF;
    int pos = tableHdrSize;
    String[] globalStrings = new String[0];
    while (pos + 8 <= arsc.length) {
      int type = bb.getShort(pos) & 0xFFFF;
      int hdrSize = bb.getShort(pos + 2) & 0xFFFF;
      int chunkSize = bb.getInt(pos + 4);
      if (chunkSize <= 0 || pos + chunkSize > arsc.length) break;

      if (type == 0x0001 && globalStrings.length == 0) {
        globalStrings = readStringPoolStrings(arsc, pos);
      } else if (type == 0x0200) {
        // RES_TABLE_PACKAGE_TYPE
        int pkgId = bb.getInt(pos + 8);
        int subPos = pos + hdrSize;
        int pkgEnd = pos + chunkSize;
        while (subPos + 8 <= pkgEnd) {
          int st = bb.getShort(subPos) & 0xFFFF;
          int sh = bb.getShort(subPos + 2) & 0xFFFF;
          int sc = bb.getInt(subPos + 4);
          if (sc <= 0 || subPos + sc > pkgEnd) break;
          if (st == 0x0201 && subPos + 20 <= pkgEnd) {
            // RES_TABLE_TYPE_TYPE
            int typeId = bb.get(subPos + 8) & 0xFF;
            int flags = bb.get(subPos + 9) & 0xFF;
            int entryCount = bb.getInt(subPos + 12);
            int entriesStart = bb.getInt(subPos + 16);
            boolean isSparse = (flags & 0x01) != 0;
            boolean isOffset16 = (flags & 0x02) != 0;
            int offsetsPos = subPos + sh;
            int entriesBase = subPos + entriesStart;

            if (isSparse) {
              for (int i = 0; i < entryCount && offsetsPos + (i + 1) * 4 <= subPos + sc; i++) {
                int entryIdx = bb.getShort(offsetsPos + i * 4) & 0xFFFF;
                int off = (bb.getShort(offsetsPos + i * 4 + 2) & 0xFFFF) * 4;
                int resId = (pkgId << 24) | (typeId << 16) | entryIdx;
                if (targetIds.contains(resId)) {
                  addPathFromEntry(bb, entriesBase + off, subPos + sc, globalStrings, resId, out);
                }
              }
            } else {
              for (int i = 0; i < entryCount; i++) {
                int resId = (pkgId << 24) | (typeId << 16) | i;
                if (!targetIds.contains(resId)) continue;
                int off;
                if (isOffset16) {
                  if (offsetsPos + (i + 1) * 2 > subPos + sc) break;
                  int raw16 = bb.getShort(offsetsPos + i * 2) & 0xFFFF;
                  if (raw16 == 0xFFFF) continue;
                  off = raw16 * 4;
                } else {
                  if (offsetsPos + (i + 1) * 4 > subPos + sc) break;
                  off = bb.getInt(offsetsPos + i * 4);
                  if (off == -1) continue;
                }
                addPathFromEntry(bb, entriesBase + off, subPos + sc, globalStrings, resId, out);
              }
            }
          }
          subPos += sc;
        }
      }
      pos += chunkSize;
    }
    return out;
  }

  private static void addPathFromEntry(ByteBuffer bb, int entryPos, int limit, String[] strings, int resId, Map<Integer, List<String>> out) {
    if (entryPos + 8 > limit) return;
    int eSize = bb.getShort(entryPos) & 0xFFFF;
    int eFlags = bb.getShort(entryPos + 2) & 0xFFFF;
    if ((eFlags & 0x01) != 0) return; // complex bag entry
    int valPos = entryPos + eSize;
    if (valPos + 8 > limit) return;
    int valType = bb.get(valPos + 3) & 0xFF;
    int valData = bb.getInt(valPos + 4);
    if (valType == 0x03 && valData >= 0 && valData < strings.length) {
      String path = strings[valData];
      if (path != null && !path.isEmpty()) {
        List<String> list = out.get(resId);
        if (list == null) {
          list = new ArrayList<>();
          out.put(resId, list);
        }
        if (!list.contains(path)) list.add(path);
      }
    }
  }

  // ==================== GENERIC STRING POOL READER / REWRITER ====================

  private interface StrTransform {
    String apply(String s);
  }

  private static String[] readStringPoolStrings(byte[] data, int pos) {
    ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    int hdrSize = bb.getShort(pos + 2) & 0xFFFF;
    int strCount = bb.getInt(pos + 8);
    int flags = bb.getInt(pos + 16);
    int stringsStart = bb.getInt(pos + 20);
    boolean isUtf8 = (flags & 0x100) != 0;
    String[] out = new String[strCount];
    int offBase = pos + hdrSize;
    int dataBase = pos + stringsStart;
    for (int i = 0; i < strCount; i++) {
      int rel = bb.getInt(offBase + i * 4);
      int p = dataBase + rel;
      if (p < 0 || p >= data.length) { out[i] = ""; continue; }
      if (isUtf8) {
        int[] cLen = readLen8(data, p);
        int[] bLen = readLen8(data, cLen[1]);
        int end = Math.min(data.length, bLen[1] + bLen[0]);
        out[i] = new String(data, bLen[1], Math.max(0, end - bLen[1]), StandardCharsets.UTF_8);
      } else {
        int[] cLen = readLen16(data, p);
        int byteLen = cLen[0] * 2;
        int end = Math.min(data.length, cLen[1] + byteLen);
        out[i] = new String(data, cLen[1], Math.max(0, end - cLen[1]), StandardCharsets.UTF_16LE);
      }
    }
    return out;
  }

  private static byte[] rewriteStringPoolChunk(byte[] data, int pos, StrTransform fn) throws Exception {
    ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    int hdrSize = bb.getShort(pos + 2) & 0xFFFF;
    int oldChunkSize = bb.getInt(pos + 4);
    int strCount = bb.getInt(pos + 8);
    int styleCount = bb.getInt(pos + 12);
    int flags = bb.getInt(pos + 16);
    int oldStylesStart = bb.getInt(pos + 24);
    boolean isUtf8 = (flags & 0x100) != 0;

    String[] orig = readStringPoolStrings(data, pos);
    boolean changed = false;
    String[] mapped = new String[orig.length];
    for (int i = 0; i < orig.length; i++) {
      mapped[i] = fn.apply(orig[i]);
      if (!orig[i].equals(mapped[i])) changed = true;
    }
    if (!changed) {
      return Arrays.copyOfRange(data, pos, pos + oldChunkSize);
    }

    ByteArrayOutputStream strBuf = new ByteArrayOutputStream();
    int[] newOffsets = new int[strCount];
    for (int i = 0; i < strCount; i++) {
      newOffsets[i] = strBuf.size();
      String s = mapped[i] != null ? mapped[i] : "";
      if (isUtf8) {
        byte[] utf8 = s.getBytes(StandardCharsets.UTF_8);
        writeLen8(strBuf, s.length());
        writeLen8(strBuf, utf8.length);
        strBuf.write(utf8);
        strBuf.write(0);
      } else {
        byte[] utf16 = s.getBytes(StandardCharsets.UTF_16LE);
        writeLen16(strBuf, s.length());
        strBuf.write(utf16);
        strBuf.write(0);
        strBuf.write(0);
      }
    }
    while ((strBuf.size() & 3) != 0) strBuf.write(0);

    int stylesDataLen = 0;
    byte[] stylesData = new byte[0];
    if (styleCount > 0 && oldStylesStart > 0) {
      int stPos = pos + oldStylesStart;
      stylesDataLen = Math.max(0, (pos + oldChunkSize) - stPos);
      stylesData = Arrays.copyOfRange(data, stPos, stPos + stylesDataLen);
    }

    int newStringsStart = hdrSize + strCount * 4 + styleCount * 4;
    int newStylesStart = styleCount > 0 ? (newStringsStart + strBuf.size()) : 0;
    int newChunkSize = newStringsStart + strBuf.size() + stylesDataLen;

    ByteArrayOutputStream out = new ByteArrayOutputStream(newChunkSize);
    ByteBuffer nh = ByteBuffer.allocate(hdrSize).order(ByteOrder.LITTLE_ENDIAN);
    nh.putShort((short) 0x0001);
    nh.putShort((short) hdrSize);
    nh.putInt(newChunkSize);
    nh.putInt(strCount);
    nh.putInt(styleCount);
    nh.putInt(flags);
    nh.putInt(newStringsStart);
    nh.putInt(newStylesStart);
    out.write(nh.array());

    ByteBuffer offBuf = ByteBuffer.allocate(strCount * 4).order(ByteOrder.LITTLE_ENDIAN);
    for (int off : newOffsets) offBuf.putInt(off);
    out.write(offBuf.array());

    if (styleCount > 0) {
      out.write(data, pos + hdrSize + strCount * 4, styleCount * 4);
    }
    out.write(strBuf.toByteArray());
    if (stylesDataLen > 0) out.write(stylesData);
    return out.toByteArray();
  }

  private static int[] readLen8(byte[] b, int p) {
    int v = b[p] & 0xFF;
    if ((v & 0x80) != 0) {
      return new int[]{((v & 0x7F) << 8) | (b[p + 1] & 0xFF), p + 2};
    }
    return new int[]{v, p + 1};
  }

  private static int[] readLen16(byte[] b, int p) {
    int v = (b[p] & 0xFF) | ((b[p + 1] & 0xFF) << 8);
    if ((v & 0x8000) != 0) {
      int v2 = (b[p + 2] & 0xFF) | ((b[p + 3] & 0xFF) << 8);
      return new int[]{((v & 0x7FFF) << 16) | v2, p + 4};
    }
    return new int[]{v, p + 2};
  }

  private static void writeLen8(ByteArrayOutputStream out, int len) {
    if (len >= 0x80) {
      out.write(((len >> 8) & 0x7F) | 0x80);
      out.write(len & 0xFF);
    } else {
      out.write(len);
    }
  }

  private static void writeLen16(ByteArrayOutputStream out, int len) {
    if (len >= 0x8000) {
      int hi = ((len >> 16) & 0x7FFF) | 0x8000;
      out.write(hi & 0xFF);
      out.write((hi >> 8) & 0xFF);
      out.write(len & 0xFF);
      out.write((len >> 8) & 0xFF);
    } else {
      out.write(len & 0xFF);
      out.write((len >> 8) & 0xFF);
    }
  }

  // ==================== PURE-JAVA DER X.509v3 SELF-SIGNED CERT ====================

  private static byte[] buildSelfSignedX509(KeyPair kp, String cn) throws Exception {
    byte[] oidSha256Rsa = derOid(new int[]{1, 2, 840, 113549, 1, 1, 11});
    byte[] sigAlgId = derSeq(derConcat(oidSha256Rsa, new byte[]{0x05, 0x00}));

    // DN: CN=CloneApp
    byte[] oidCn = derOid(new int[]{2, 5, 4, 3});
    byte[] attrCn = derSeq(derConcat(oidCn, derUtf8(cn)));
    byte[] rdn = derTag(0x31, attrCn);
    byte[] name = derSeq(rdn);

    // Validity: now - 1 day .. + 30 years
    Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
    cal.add(Calendar.DAY_OF_YEAR, -1);
    SimpleDateFormat fmt = new SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US);
    fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
    byte[] notBefore = derTag(0x17, fmt.format(cal.getTime()).getBytes(StandardCharsets.US_ASCII));
    cal.add(Calendar.YEAR, 30);
    SimpleDateFormat gfmt = new SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US);
    gfmt.setTimeZone(TimeZone.getTimeZone("UTC"));
    byte[] notAfter = derTag(0x18, gfmt.format(cal.getTime()).getBytes(StandardCharsets.US_ASCII));
    byte[] validity = derSeq(derConcat(notBefore, notAfter));

    // Serial: random positive 63-bit integer
    BigInteger serial = new BigInteger(63, new SecureRandom()).abs().add(BigInteger.ONE);
    byte[] serialDer = derInt(serial);
    byte[] version = derTag(0xA0, derInt(BigInteger.valueOf(2))); // v3
    byte[] spki = kp.getPublic().getEncoded();

    byte[] tbs = derSeq(derConcat(version, serialDer, sigAlgId, name, validity, name, spki));
    Signature sig = Signature.getInstance("SHA256withRSA");
    sig.initSign(kp.getPrivate());
    sig.update(tbs);
    byte[] sigBytes = sig.sign();
    byte[] sigBitStr = derBitString(sigBytes);
    return derSeq(derConcat(tbs, sigAlgId, sigBitStr));
  }

  private static byte[] derTag(int tag, byte[] content) {
    ByteArrayOutputStream bos = new ByteArrayOutputStream(content.length + 6);
    bos.write(tag);
    int len = content.length;
    if (len < 0x80) {
      bos.write(len);
    } else if (len < 0x100) {
      bos.write(0x81);
      bos.write(len);
    } else if (len < 0x10000) {
      bos.write(0x82);
      bos.write((len >> 8) & 0xFF);
      bos.write(len & 0xFF);
    } else {
      bos.write(0x83);
      bos.write((len >> 16) & 0xFF);
      bos.write((len >> 8) & 0xFF);
      bos.write(len & 0xFF);
    }
    bos.write(content, 0, content.length);
    return bos.toByteArray();
  }

  private static byte[] derSeq(byte[] content) { return derTag(0x30, content); }

  private static byte[] derUtf8(String s) {
    return derTag(0x0C, s.getBytes(StandardCharsets.UTF_8));
  }

  private static byte[] derInt(BigInteger bi) {
    return derTag(0x02, bi.toByteArray());
  }

  private static byte[] derBitString(byte[] bytes) {
    byte[] v = new byte[bytes.length + 1];
    v[0] = 0x00;
    System.arraycopy(bytes, 0, v, 1, bytes.length);
    return derTag(0x03, v);
  }

  private static byte[] derOid(int[] oid) {
    ByteArrayOutputStream bos = new ByteArrayOutputStream();
    bos.write(oid[0] * 40 + oid[1]);
    for (int i = 2; i < oid.length; i++) {
      int v = oid[i];
      byte[] tmp = new byte[5];
      int n = 0;
      tmp[n++] = (byte) (v & 0x7F);
      v >>>= 7;
      while (v > 0) {
        tmp[n++] = (byte) ((v & 0x7F) | 0x80);
        v >>>= 7;
      }
      for (int j = n - 1; j >= 0; j--) bos.write(tmp[j]);
    }
    return derTag(0x06, bos.toByteArray());
  }

  private static byte[] derConcat(byte[]... parts) {
    int total = 0;
    for (byte[] p : parts) total += p.length;
    byte[] out = new byte[total];
    int o = 0;
    for (byte[] p : parts) {
      System.arraycopy(p, 0, out, o, p.length);
      o += p.length;
    }
    return out;
  }
}
