package org.telegram.messenger;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public class DrgTdata {
  public static final int REQ_PICK_TDATA_ZIP = 98761;
  private static final int TDF_VERSION = 4016008;
  private static final int TL_BOOL_TRUE = 0x997275b5;
  private static final int TL_BOOL_FALSE = 0xbc799737;
  private static final char[] HEX = "0123456789ABCDEF".toCharArray();
  private static final SecureRandom SRND = new SecureRandom();
  private static volatile Context pendingImportCtx = null;

  private static final String[][] DEFAULT_DC_V4 = {
    {},
    {"149.154.175.50"},
    {"149.154.167.51", "95.161.76.100"},
    {"149.154.175.100"},
    {"149.154.167.91"},
    {"149.154.171.5"}
  };
  private static final String[] DEFAULT_DC_V6 = {
    "",
    "2001:b28:f23d:f001:0000:0000:0000:000a",
    "2001:67c:4e8:f002:0000:0000:0000:000a",
    "2001:b28:f23d:f003:0000:0000:0000:000a",
    "2001:67c:4e8:f004:0000:0000:0000:000a",
    "2001:b28:f23f:f005:0000:0000:0000:000a"
  };

  public static class SessionData {
    public long userId;
    public int mainDcId;
    public final Map<Integer, byte[]> keys = new LinkedHashMap<>();
  }

  // ===== UI: IMPORT TDATA (1 account) =====

  public static void openImportDialog(final Context rawCtx) {
    try {
      final Context ctx = DrgPluginManager.safeDialogCtx(rawCtx);
      new AlertDialog.Builder(ctx)
          .setTitle(DrgLang.get("td_login"))
          .setMessage(DrgLang.get("td_import_instr"))
          .setPositiveButton(DrgLang.get("td_pick_zip"), (d, w) -> launchZipPicker(ctx))
          .setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null)
          .show();
    } catch (Throwable t) {
      DrgPluginManager.toast("TData: " + t.getMessage());
    }
  }

  private static void launchZipPicker(final Context ctx) {
    try {
      Context actCtx = DrgPluginManager.safeDialogCtx(ctx);
      if (!(actCtx instanceof Activity)) {
        DrgPluginManager.toast(DrgLang.get("td_err_read"));
        return;
      }
      pendingImportCtx = actCtx;
      Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
      intent.addCategory(Intent.CATEGORY_OPENABLE);
      intent.setType("*/*");
      intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"});
      ((Activity) actCtx).startActivityForResult(intent, REQ_PICK_TDATA_ZIP);
    } catch (Throwable t) {
      try {
        Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
        fallback.setType("*/*");
        fallback.addCategory(Intent.CATEGORY_OPENABLE);
        ((Activity) DrgPluginManager.safeDialogCtx(ctx)).startActivityForResult(fallback, REQ_PICK_TDATA_ZIP);
      } catch (Throwable t2) {
        DrgPluginManager.toast("TData: " + t2.getMessage());
      }
    }
  }

  public static boolean onActivityResult(final Activity act, int requestCode, int resultCode, Intent data) {
    if (requestCode != REQ_PICK_TDATA_ZIP) return false;
    if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) return true;
    final Uri uri = data.getData();
    final Context ctx = act != null ? act : (pendingImportCtx != null ? pendingImportCtx : ApplicationLoader.applicationContext);
    importFromZipUri(ctx, uri, "");
    return true;
  }

  private static void importFromZipUri(final Context ctx, final Uri uri, final String passcode) {
    DrgPluginManager.updateProgressBanner(DrgLang.get("td_importing"), false);
    new Thread(() -> {
      try {
        Map<String, byte[]> files = readZipEntries(ctx, uri);
        if (files.isEmpty()) {
          DrgPluginManager.updateProgressBanner("", true);
          DrgPluginManager.toast(DrgLang.get("td_err_not_found"));
          return;
        }
        SessionData sd = parseTdataMap(files, passcode);
        if (sd == null) {
          DrgPluginManager.updateProgressBanner("", true);
          if (passcode.isEmpty()) {
            DrgPluginManager.H.post(() -> askPasscodeAndRetry(ctx, uri));
          } else {
            DrgPluginManager.toast(DrgLang.get("td_err_pass"));
          }
          return;
        }
        int slot = findFreeAccountSlot();
        if (slot < 0) {
          DrgPluginManager.updateProgressBanner("", true);
          DrgPluginManager.toast(DrgLang.get("td_err_full"));
          return;
        }
        writeTgnetDat(slot, sd);
        setupImportedUserConfig(slot, sd.userId);
        DrgPluginManager.updateProgressBanner("", true);
        DrgPluginManager.H.post(() -> {
          DrgPluginManager.toast(DrgLang.get("td_import_ok"));
          DrgPluginManager.H.postDelayed(() -> restartApp(ctx), 650L);
        });
      } catch (Throwable t) {
        DrgPluginManager.updateProgressBanner("", true);
        DrgPluginManager.toast(DrgLang.get("td_err_read") + ": " + t.getMessage());
      }
    }).start();
  }

  private static void askPasscodeAndRetry(final Context rawCtx, final Uri uri) {
    try {
      final Context ctx = DrgPluginManager.safeDialogCtx(rawCtx);
      LinearLayout box = new LinearLayout(ctx);
      box.setOrientation(LinearLayout.VERTICAL);
      int pad = AndroidUtilities.dp(20);
      box.setPadding(pad, AndroidUtilities.dp(8), pad, AndroidUtilities.dp(4));
      final EditText et = new EditText(ctx);
      et.setHint(DrgLang.get("td_pass_hint"));
      int txtCol = Theme.getColor(Theme.key_dialogTextBlack);
      if (txtCol == 0) txtCol = 0xFFFFFFFF;
      et.setTextColor(txtCol);
      et.setSingleLine(true);
      et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
      box.addView(et, new LinearLayout.LayoutParams(-1, -2));

      new AlertDialog.Builder(ctx)
          .setTitle(DrgLang.get("td_pass_title"))
          .setView(box)
          .setPositiveButton(DrgPluginManager.tgStr("Done", "Готово", "Готово", "Done"), (d, w) -> {
            String p = et.getText() != null ? et.getText().toString() : "";
            importFromZipUri(ctx, uri, p);
          })
          .setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null)
          .show();
    } catch (Throwable ignored) {}
  }

  private static int findFreeAccountSlot() {
    for (int i = 0; i < 100; i++) {
      try {
        if (!UserConfig.getInstance(i).isClientActivated()) return i;
      } catch (Throwable ignored) {}
    }
    return -1;
  }

  private static void setupImportedUserConfig(int slot, long userId) {
    try {
      TLRPC.TL_user u = new TLRPC.TL_user();
      u.id = userId;
      u.self = true;
      u.first_name = "DrgGram";
      u.last_name = "";
      u.phone = "";
      UserConfig uc = UserConfig.getInstance(slot);
      uc.setCurrentUser(u);
      uc.loginTime = (int) (System.currentTimeMillis() / 1000L);
      uc.registeredForPush = false;
      uc.saveConfig(true);

      UserConfig.selectedAccount = slot;
      UserConfig.getInstance(0).saveConfig(false);
      ApplicationLoader.applicationContext.getSharedPreferences("drg_global", 0)
          .edit().putBoolean("td_sync_" + slot, true).commit();
    } catch (Throwable ignored) {}
  }

  public static void syncImportedUserIfNeeded(final int a) {
    try {
      if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return;
      if (!ApplicationLoader.applicationContext.getSharedPreferences("drg_global", 0).getBoolean("td_sync_" + a, false)) return;
      if (!DrgPluginManager.isNativeInit(a) || !UserConfig.getInstance(a).isClientActivated()) return;
      ApplicationLoader.applicationContext.getSharedPreferences("drg_global", 0).edit().remove("td_sync_" + a).apply();

      TLRPC.TL_users_getUsers req = new TLRPC.TL_users_getUsers();
      req.id.add(new TLRPC.TL_inputUserSelf());
      ConnectionsManager.getInstance(a).sendRequest(req, (res, err) -> {
        if (res instanceof org.telegram.tgnet.Vector) {
          org.telegram.tgnet.Vector vec = (org.telegram.tgnet.Vector) res;
          if (!vec.objects.isEmpty() && vec.objects.get(0) instanceof TLRPC.User) {
            final TLRPC.User realUser = (TLRPC.User) vec.objects.get(0);
            DrgPluginManager.H.post(() -> {
              try {
                UserConfig.getInstance(a).setCurrentUser(realUser);
                UserConfig.getInstance(a).saveConfig(true);
                MessagesController.getInstance(a).putUser(realUser, false);
                NotificationCenter.getInstance(a).postNotificationName(NotificationCenter.mainUserInfoChanged);
              } catch (Throwable ignored) {}
            });
          }
        }
      });
    } catch (Throwable ignored) {}
  }

  private static void restartApp(Context ctx) {
    try {
      Context app = ApplicationLoader.applicationContext != null ? ApplicationLoader.applicationContext : ctx.getApplicationContext();
      Intent i = app.getPackageManager().getLaunchIntentForPackage(app.getPackageName());
      if (i != null) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        app.startActivity(i);
      }
      Runtime.getRuntime().exit(0);
    } catch (Throwable ignored) {}
  }

  // ===== UI: EXPORT TDATA (ALL OR SINGLE ACCOUNT) =====

  public static void openExportDialog(final Context rawCtx) {
    try {
      final Context ctx = DrgPluginManager.safeDialogCtx(rawCtx);
      final List<Integer> active = DrgPluginManager.getSortedActiveAccounts();
      if (active.isEmpty()) {
        DrgPluginManager.toast(DrgLang.get("td_no_accs"));
        return;
      }
      new AlertDialog.Builder(ctx)
          .setTitle(DrgLang.get("td_export"))
          .setMessage(DrgLang.get("td_export_warn"))
          .setPositiveButton(DrgLang.get("td_export_all") + " (" + active.size() + ")", (d, w) -> exportAccountsAsync(ctx, active, true))
          .setNeutralButton(DrgLang.get("td_export_one"), (d, w) -> openSingleAccountExportPicker(ctx, active))
          .setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null)
          .show();
    } catch (Throwable t) {
      DrgPluginManager.toast("TData: " + t.getMessage());
    }
  }

  private static void openSingleAccountExportPicker(final Context ctx, final List<Integer> active) {
    try {
      final List<String> labels = new ArrayList<>();
      for (int i = 0; i < active.size(); i++) {
        int acc = active.get(i);
        labels.add((i + 1) + ". " + accountDisplayName(acc));
      }
      new AlertDialog.Builder(ctx)
          .setTitle(DrgLang.get("td_export_one"))
          .setItems(labels.toArray(new String[0]), (d, ix) -> {
            List<Integer> single = new ArrayList<>();
            single.add(active.get(ix));
            exportAccountsAsync(ctx, single, false);
          })
          .setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null)
          .show();
    } catch (Throwable ignored) {}
  }

  private static String accountDisplayName(int acc) {
    try {
      TLRPC.User u = UserConfig.getInstance(acc).getCurrentUser();
      if (u != null) {
        String name = ((u.first_name != null ? u.first_name : "") + " " + (u.last_name != null ? u.last_name : "")).trim();
        String phone = (u.phone != null && !u.phone.isEmpty()) ? ("+" + u.phone) : "";
        if (!name.isEmpty() && !phone.isEmpty()) return name + " (" + phone + ")";
        if (!name.isEmpty()) return name;
        if (!phone.isEmpty()) return phone;
        return "ID_" + u.id;
      }
    } catch (Throwable ignored) {}
    return "Account_" + (acc + 1);
  }

  private static String safeFolderName(String s) {
    if (s == null || s.isEmpty()) return "account";
    String clean = s.replaceAll("[\\\\/:*?\"<>|\\s]+", "_").replaceAll("_+", "_");
    if (clean.length() > 36) clean = clean.substring(0, 36);
    return clean.isEmpty() ? "account" : clean;
  }

  private static void exportAccountsAsync(final Context ctx, final List<Integer> accs, final boolean allMode) {
    DrgPluginManager.updateProgressBanner(DrgLang.get("td_exporting") + " 0/" + accs.size(), false);
    new Thread(() -> {
      try {
        ByteArrayOutputStream zipBos = new ByteArrayOutputStream();
        int exported = 0;
        try (ZipOutputStream zos = new ZipOutputStream(zipBos)) {
          for (int idx = 0; idx < accs.size(); idx++) {
            int acc = accs.get(idx);
            DrgPluginManager.updateProgressBanner(DrgLang.get("td_exporting") + " " + (idx + 1) + "/" + accs.size(), false);
            File tgnetFile = getTgnetFile(acc);
            if (tgnetFile == null || !tgnetFile.exists()) continue;
            SessionData sd = readTgnetDat(tgnetFile);
            if (sd == null || sd.keys.isEmpty()) continue;
            long uid = 0;
            try { uid = UserConfig.getInstance(acc).getClientUserId(); } catch (Throwable ignored) {}
            if (uid <= 0) continue;
            sd.userId = uid;

            Map<String, byte[]> tdataFiles = buildTdataFiles(sd);
            String prefix = allMode ? ((idx + 1) + "_" + safeFolderName(accountDisplayName(acc)) + "/tdata/") : "tdata/";
            for (Map.Entry<String, byte[]> en : tdataFiles.entrySet()) {
              ZipEntry ze = new ZipEntry(prefix + en.getKey());
              zos.putNextEntry(ze);
              if (en.getValue() != null && en.getValue().length > 0) {
                zos.write(en.getValue());
              }
              zos.closeEntry();
            }
            exported++;
          }
        }
        DrgPluginManager.updateProgressBanner("", true);
        if (exported == 0) {
          DrgPluginManager.toast(DrgLang.get("td_no_accs"));
          return;
        }
        String ts = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
        String fname = allMode
            ? ("DrgGram_TData_ALL_" + exported + "_" + ts + ".zip")
            : ("DrgGram_TData_" + safeFolderName(accountDisplayName(accs.get(0))) + "_" + ts + ".zip");
        byte[] zipBytes = zipBos.toByteArray();
        String savedPath = saveZipToDownloads(ctx, fname, zipBytes);
        DrgPluginManager.toast(DrgLang.get("td_export_ok") + "\n" + savedPath);
      } catch (Throwable t) {
        DrgPluginManager.updateProgressBanner("", true);
        DrgPluginManager.toast("Export error: " + t.getMessage());
      }
    }).start();
  }

  private static String saveZipToDownloads(Context ctx, String fileName, byte[] data) throws Exception {
    Context app = ApplicationLoader.applicationContext != null ? ApplicationLoader.applicationContext : ctx.getApplicationContext();
    if (Build.VERSION.SDK_INT >= 29) {
      ContentValues cv = new ContentValues();
      cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
      cv.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
      cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
      Uri uri = app.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
      if (uri != null) {
        try (OutputStream os = app.getContentResolver().openOutputStream(uri)) {
          if (os != null) {
            os.write(data);
            os.flush();
            return "Downloads/" + fileName;
          }
        }
      }
    }
    File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
    if (!dl.exists()) dl.mkdirs();
    File out = new File(dl, fileName);
    try (FileOutputStream fos = new FileOutputStream(out)) {
      fos.write(data);
      fos.flush();
    }
    return out.getAbsolutePath();
  }

  // ===== TGNET.DAT READER & WRITER (Matches ConnectionsManager.cpp v5 & Datacenter.cpp v13) =====

  private static File getTgnetFile(int acc) {
    File base = ApplicationLoader.getFilesDirFixed();
    if (acc == 0) return new File(base, "tgnet.dat");
    File dir = new File(base, "account" + acc);
    return new File(dir, "tgnet.dat");
  }

  private static SessionData readTgnetDat(File file) {
    try {
      byte[] raw = readAllBytes(file);
      if (raw.length < 16) return null;
      ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
      int first = bb.getInt();
      if (first != raw.length - 4) {
        bb.position(0);
      }
      int version = bb.getInt();
      if (version <= 0 || version > 20) return null;
      readTlBool(bb); // testBackend
      if (version >= 3) readTlBool(bb); // clientBlocked
      if (version >= 4) readTlString(bb); // lastInitSystemLangcode
      boolean hasCurrentDc = readTlBool(bb);
      if (!hasCurrentDc) return null;

      SessionData sd = new SessionData();
      sd.mainDcId = bb.getInt();
      bb.getInt(); // timeDifference
      bb.getInt(); // lastDcUpdateTime
      bb.getLong(); // pushSessionId
      if (version >= 2) readTlBool(bb); // registeredForInternalPush
      if (version >= 5) bb.getInt(); // lastServerTime

      int sessCount = bb.getInt();
      for (int i = 0; i < sessCount; i++) bb.getLong();

      int dcCount = bb.getInt();
      for (int i = 0; i < dcCount; i++) {
        int dcVer = bb.getInt();
        if (dcVer < 2 || dcVer > 30) break;
        int dcId = bb.getInt();
        if (dcVer >= 3) bb.getInt(); // lastInitVersion
        if (dcVer >= 10) bb.getInt(); // lastInitMediaVersion
        int listCnt = (dcVer >= 5) ? 4 : 1;
        for (int b = 0; b < listCnt; b++) {
          int len = bb.getInt();
          for (int a = 0; a < len; a++) {
            readTlString(bb);
            bb.getInt(); // port
            if (dcVer >= 7) bb.getInt(); // flags
            if (dcVer >= 9) readTlString(bb); // secret
          }
        }
        boolean isCdn = (dcVer >= 6) && readTlBool(bb);
        int permLen = bb.getInt();
        byte[] permKey = null;
        if (permLen > 0) {
          permKey = new byte[permLen];
          bb.get(permKey);
        }
        if (dcVer >= 4) {
          bb.getLong(); // authKeyPermId
        } else {
          int idLen = bb.getInt();
          if (idLen != 0) bb.getLong();
        }
        if (dcVer >= 8) {
          int tLen = bb.getInt();
          if (tLen > 0) bb.position(bb.position() + tLen);
          bb.getLong();
        }
        if (dcVer >= 12) {
          int mtLen = bb.getInt();
          if (mtLen > 0) bb.position(bb.position() + mtLen);
          bb.getLong();
        }
        bb.getInt(); // authorized
        int sLen = bb.getInt();
        for (int a = 0; a < sLen; a++) { bb.getInt(); bb.getInt(); bb.getLong(); }
        if (dcVer >= 13) {
          int msLen = bb.getInt();
          for (int a = 0; a < msLen; a++) { bb.getInt(); bb.getInt(); bb.getLong(); }
        }
        if (!isCdn && permKey != null && permKey.length == 256 && dcId >= 1 && dcId <= 5) {
          sd.keys.put(dcId, permKey);
        }
      }
      if (sd.mainDcId < 1 || sd.mainDcId > 5 || !sd.keys.containsKey(sd.mainDcId)) {
        if (!sd.keys.isEmpty()) sd.mainDcId = sd.keys.keySet().iterator().next();
      }
      return sd.keys.isEmpty() ? null : sd;
    } catch (Throwable ignored) {
      return null;
    }
  }

  private static void writeTgnetDat(int slot, SessionData sd) throws Exception {
    ByteArrayOutputStream payload = new ByteArrayOutputStream(4096);
    writeInt32LE(payload, 5); // ConnectionsManager configVersion = 5
    writeTlBool(payload, false); // testBackend
    writeTlBool(payload, false); // clientBlocked
    writeTlString(payload, ""); // lastInitSystemLangcode
    writeTlBool(payload, true); // currentDatacenter != nullptr

    writeInt32LE(payload, sd.mainDcId);
    writeInt32LE(payload, 0); // timeDifference
    writeInt32LE(payload, 0); // lastDcUpdateTime
    long pushSess = SRND.nextLong();
    if (pushSess == 0) pushSess = 0x123456789ABCDEF0L;
    writeInt64LE(payload, pushSess);
    writeTlBool(payload, false); // registeredForInternalPush
    writeInt32LE(payload, (int) (System.currentTimeMillis() / 1000L)); // currentTime

    writeInt32LE(payload, 0); // sessionsCount
    writeInt32LE(payload, 5); // 5 datacenters (DC 1..5)

    for (int dcId = 1; dcId <= 5; dcId++) {
      writeInt32LE(payload, 13); // Datacenter configVersion = 13
      writeInt32LE(payload, dcId);
      writeInt32LE(payload, 0); // lastInitVersion
      writeInt32LE(payload, 0); // lastInitMediaVersion

      // 0: addressesIpv4
      String[] v4 = DEFAULT_DC_V4[dcId];
      writeInt32LE(payload, v4.length);
      for (String ip : v4) {
        writeTlString(payload, ip);
        writeInt32LE(payload, 443);
        writeInt32LE(payload, 0);
        writeTlString(payload, "");
      }
      // 1: addressesIpv6
      writeInt32LE(payload, 1);
      writeTlString(payload, DEFAULT_DC_V6[dcId]);
      writeInt32LE(payload, 443);
      writeInt32LE(payload, 1);
      writeTlString(payload, "");
      // 2: addressesIpv4Download
      writeInt32LE(payload, 0);
      // 3: addressesIpv6Download
      writeInt32LE(payload, 0);

      writeTlBool(payload, false); // isCdnDatacenter

      byte[] key = sd.keys.get(dcId);
      if (key != null && key.length == 256) {
        writeInt32LE(payload, 256);
        payload.write(key);
        writeInt64LE(payload, calcAuthKeyId(key));
      } else {
        writeInt32LE(payload, 0);
        writeInt64LE(payload, 0L);
      }
      // authKeyTemp
      writeInt32LE(payload, 0);
      writeInt64LE(payload, 0L);
      // authKeyMediaTemp
      writeInt32LE(payload, 0);
      writeInt64LE(payload, 0L);

      writeInt32LE(payload, (key != null && key.length == 256) ? 1 : 0); // authorized
      writeInt32LE(payload, 0); // serverSalts
      writeInt32LE(payload, 0); // mediaServerSalts
    }

    byte[] body = payload.toByteArray();
    File target = getTgnetFile(slot);
    File parent = target.getParentFile();
    if (parent != null && !parent.exists()) parent.mkdirs();
    File bak = new File(parent, "tgnet.dat.bak");
    if (bak.exists()) bak.delete();

    try (FileOutputStream fos = new FileOutputStream(target)) {
      writeInt32LE(fos, body.length); // Config.cpp 4-byte length prefix
      fos.write(body);
      fos.flush();
      fos.getFD().sync();
    }
  }

  // ===== TDATA PARSER & BUILDER (Telegram Desktop Format) =====

  private static Map<String, byte[]> readZipEntries(Context ctx, Uri uri) throws Exception {
    Map<String, byte[]> map = new LinkedHashMap<>();
    try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
      if (is == null) return map;
      try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(is))) {
        ZipEntry ze;
        byte[] buf = new byte[8192];
        while ((ze = zis.getNextEntry()) != null) {
          if (ze.isDirectory()) continue;
          String name = ze.getName().replace('\\', '/');
          ByteArrayOutputStream bos = new ByteArrayOutputStream();
          int r;
          long tot = 0;
          while ((r = zis.read(buf)) != -1) {
            tot += r;
            if (tot > 8 * 1024 * 1024) break;
            bos.write(buf, 0, r);
          }
          map.put(name, bos.toByteArray());
        }
      }
    }
    return map;
  }

  private static SessionData parseTdataMap(Map<String, byte[]> files, String passcode) throws Exception {
    String keyPath = null;
    for (String k : files.keySet()) {
      String base = k.contains("/") ? k.substring(k.lastIndexOf('/') + 1) : k;
      if ("key_datas".equals(base) || "key_data".equals(base) || "key_data0".equals(base) || "key_data1".equals(base)) {
        keyPath = k;
        break;
      }
    }
    if (keyPath == null) throw new Exception("key_datas not found");
    String dirPrefix = keyPath.contains("/") ? keyPath.substring(0, keyPath.lastIndexOf('/') + 1) : "";

    byte[] kdPayload = readTdfPayload(files.get(keyPath));
    if (kdPayload == null) throw new Exception("invalid key_datas TDF");
    ByteBuffer kd = ByteBuffer.wrap(kdPayload).order(ByteOrder.BIG_ENDIAN);
    byte[] salt = readQByteArray(kd);
    byte[] keyEncrypted = readQByteArray(kd);
    byte[] infoEncrypted = readQByteArray(kd);
    if (salt == null || keyEncrypted == null) throw new Exception("corrupt key_datas");

    byte[] localKey = null;
    byte[] passKeyModern = createLocalKeyModern(salt, passcode);
    localKey = decryptLocal(keyEncrypted, passKeyModern);
    if (localKey == null) {
      byte[] passKeyLegacy = createLocalKeyLegacy(salt, passcode);
      localKey = decryptLocal(keyEncrypted, passKeyLegacy);
    }
    if (localKey == null || localKey.length < 256) {
      return null; // wrong passcode or encrypted
    }

    int firstAccIdx = 0;
    if (infoEncrypted != null && infoEncrypted.length > 0) {
      byte[] infoDec = decryptLocal(infoEncrypted, localKey);
      if (infoDec != null && infoDec.length >= 8) {
        ByteBuffer ib = ByteBuffer.wrap(infoDec).order(ByteOrder.BIG_ENDIAN);
        int cnt = ib.getInt();
        if (cnt > 0 && ib.remaining() >= 4) {
          firstAccIdx = ib.getInt();
        }
      }
    }

    String dataName = (firstAccIdx == 0) ? "data" : ("data#" + (firstAccIdx + 1));
    String fk = tdataFileKey(dataName);
    byte[] accRaw = null;
    for (String suf : new String[]{"s", "0", "1", ""}) {
      byte[] cand = files.get(dirPrefix + fk + suf);
      if (cand != null) { accRaw = cand; break; }
    }
    if (accRaw == null) {
      // Fallback: look for D877F783D5D3EF8Cs or any 16-hex key file in same dir
      for (Map.Entry<String, byte[]> en : files.entrySet()) {
        if (!en.getKey().startsWith(dirPrefix)) continue;
        String rel = en.getKey().substring(dirPrefix.length());
        if (!rel.contains("/") && rel.matches("[0-9A-Fa-f]{16}[s01]?")) {
          accRaw = en.getValue();
          break;
        }
      }
    }
    if (accRaw == null) throw new Exception("account key file not found");

    byte[] accPayload = readTdfPayload(accRaw);
    if (accPayload == null) throw new Exception("invalid account TDF");
    ByteBuffer ab = ByteBuffer.wrap(accPayload).order(ByteOrder.BIG_ENDIAN);
    byte[] mtpEncrypted = readQByteArray(ab);
    if (mtpEncrypted == null) throw new Exception("missing mtp data");
    byte[] mtpDec = decryptLocal(mtpEncrypted, localKey);
    if (mtpDec == null) throw new Exception("failed to decrypt mtp data");

    ByteBuffer mb = ByteBuffer.wrap(mtpDec).order(ByteOrder.BIG_ENDIAN);
    while (mb.remaining() >= 4) {
      int blockId = mb.getInt();
      if (blockId == 0x4b) { // dbiMtpAuthorization (75)
        byte[] authBytes = readQByteArray(mb);
        if (authBytes == null) throw new Exception("empty auth block");
        return parseMtpAuthBlock(authBytes);
      } else {
        // skip unknown block QByteArray if present
        if (mb.remaining() >= 4) readQByteArray(mb);
        else break;
      }
    }
    throw new Exception("dbiMtpAuthorization not found");
  }

  private static SessionData parseMtpAuthBlock(byte[] authBytes) throws Exception {
    ByteBuffer bb = ByteBuffer.wrap(authBytes).order(ByteOrder.BIG_ENDIAN);
    SessionData sd = new SessionData();
    int legacyUid = bb.getInt();
    int legacyDc = bb.getInt();
    if (legacyUid == -1 && legacyDc == -1) {
      sd.userId = bb.getLong();
      sd.mainDcId = bb.getInt();
    } else {
      sd.userId = legacyUid & 0xFFFFFFFFL;
      sd.mainDcId = legacyDc;
    }
    int keysCount = bb.getInt();
    if (keysCount <= 0 || keysCount > 32) throw new Exception("bad keys count: " + keysCount);
    for (int i = 0; i < keysCount; i++) {
      int dcId = bb.getInt();
      byte[] key = new byte[256];
      bb.get(key);
      if (dcId >= 1 && dcId <= 5) {
        sd.keys.put(dcId, key);
      }
    }
    if (sd.keys.isEmpty()) throw new Exception("no valid DC keys");
    if (sd.mainDcId < 1 || sd.mainDcId > 5 || !sd.keys.containsKey(sd.mainDcId)) {
      sd.mainDcId = sd.keys.keySet().iterator().next();
    }
    if (sd.userId <= 0) throw new Exception("invalid userId");
    return sd;
  }

  private static Map<String, byte[]> buildTdataFiles(SessionData sd) throws Exception {
    byte[] salt = new byte[32];
    SRND.nextBytes(salt);
    byte[] localKey = new byte[256];
    SRND.nextBytes(localKey);

    byte[] passKey = createLocalKeyModern(salt, "");
    byte[] keyEncrypted = encryptLocal(localKey, passKey);

    ByteArrayOutputStream infoBos = new ByteArrayOutputStream();
    writeInt32BE(infoBos, 1); // 1 account
    writeInt32BE(infoBos, 0); // account index 0
    writeInt32BE(infoBos, 0); // main account index 0
    byte[] infoEncrypted = encryptLocal(infoBos.toByteArray(), localKey);

    ByteArrayOutputStream kdBos = new ByteArrayOutputStream();
    writeQByteArray(kdBos, salt);
    writeQByteArray(kdBos, keyEncrypted);
    writeQByteArray(kdBos, infoEncrypted);
    byte[] keyDatasTdf = wrapTdf(kdBos.toByteArray());

    ByteArrayOutputStream authBos = new ByteArrayOutputStream();
    writeInt32BE(authBos, -1); // 64-bit userId marker
    writeInt32BE(authBos, -1);
    writeInt64BE(authBos, sd.userId);
    writeInt32BE(authBos, sd.mainDcId);
    writeInt32BE(authBos, sd.keys.size());
    for (Map.Entry<Integer, byte[]> en : sd.keys.entrySet()) {
      writeInt32BE(authBos, en.getKey());
      authBos.write(en.getValue());
    }
    writeInt32BE(authBos, 0); // keysToDestroy = 0

    ByteArrayOutputStream mtpPlain = new ByteArrayOutputStream();
    writeInt32BE(mtpPlain, 0x4b); // dbiMtpAuthorization
    writeQByteArray(mtpPlain, authBos.toByteArray());

    byte[] mtpEncrypted = encryptLocal(mtpPlain.toByteArray(), localKey);
    ByteArrayOutputStream accBos = new ByteArrayOutputStream();
    writeQByteArray(accBos, mtpEncrypted);
    byte[] accTdf = wrapTdf(accBos.toByteArray());

    String fk = tdataFileKey("data"); // D877F783D5D3EF8C
    Map<String, byte[]> out = new LinkedHashMap<>();
    out.put("key_datas", keyDatasTdf);
    out.put(fk + "s", accTdf);
    return out;
  }

  // ===== CRYPTO PRIMITIVES (AES-256-IGE, PBKDF2-SHA512/SHA1, TDF$, oldmtp KDF) =====

  private static String tdataFileKey(String name) throws Exception {
    byte[] md5 = MessageDigest.getInstance("MD5").digest(name.getBytes(StandardCharsets.UTF_8));
    StringBuilder sb = new StringBuilder(16);
    for (int i = 0; i < 8; i++) {
      int b = md5[i] & 0xFF;
      sb.append(HEX[b & 0x0F]).append(HEX[(b >>> 4) & 0x0F]);
    }
    return sb.toString();
  }

  private static byte[] wrapTdf(byte[] data) throws Exception {
    MessageDigest md5 = MessageDigest.getInstance("MD5");
    md5.update(data);
    byte[] tail = new byte[12];
    ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(data.length)
        .putInt(TDF_VERSION)
        .put((byte) 'T').put((byte) 'D').put((byte) 'F').put((byte) '$');
    md5.update(tail);
    byte[] hash = md5.digest();

    ByteArrayOutputStream bos = new ByteArrayOutputStream(8 + data.length + 16);
    bos.write(new byte[]{'T', 'D', 'F', '$'});
    writeInt32LE(bos, TDF_VERSION);
    bos.write(data);
    bos.write(hash);
    return bos.toByteArray();
  }

  private static byte[] readTdfPayload(byte[] raw) throws Exception {
    if (raw == null || raw.length < 24) return null;
    if (raw[0] != 'T' || raw[1] != 'D' || raw[2] != 'F' || raw[3] != '$') return null;
    int ver = ByteBuffer.wrap(raw, 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
    int dataLen = raw.length - 24;
    byte[] data = Arrays.copyOfRange(raw, 8, 8 + dataLen);
    byte[] expectedMd5 = Arrays.copyOfRange(raw, raw.length - 16, raw.length);

    MessageDigest md5 = MessageDigest.getInstance("MD5");
    md5.update(data);
    byte[] tail = new byte[12];
    ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(dataLen)
        .putInt(ver)
        .put((byte) 'T').put((byte) 'D').put((byte) 'F').put((byte) '$');
    md5.update(tail);
    if (!Arrays.equals(md5.digest(), expectedMd5)) return null;
    return data;
  }

  private static byte[] createLocalKeyModern(byte[] salt, String passcode) throws Exception {
    byte[] passBytes = passcode.getBytes(StandardCharsets.UTF_8);
    MessageDigest sha512 = MessageDigest.getInstance("SHA-512");
    sha512.update(salt);
    sha512.update(passBytes);
    sha512.update(salt);
    byte[] hash = sha512.digest();
    int iters = passBytes.length == 0 ? 1 : 100000;
    return pbkdf2("HmacSHA512", hash, salt, iters, 256);
  }

  private static byte[] createLocalKeyLegacy(byte[] salt, String passcode) throws Exception {
    byte[] passBytes = passcode.getBytes(StandardCharsets.UTF_8);
    int iters = passBytes.length == 0 ? 4 : 4000;
    return pbkdf2("HmacSHA1", passBytes, salt, iters, 256);
  }

  private static byte[] pbkdf2(String alg, byte[] password, byte[] salt, int iterations, int dkLen) throws Exception {
    Mac mac = Mac.getInstance(alg);
    mac.init(new SecretKeySpec(password.length > 0 ? password : new byte[]{0}, alg));
    if (password.length == 0) {
      // Standard HMAC with empty key: use zero-length key bytes via manual key block
      mac = Mac.getInstance(alg);
      mac.init(new SecretKeySpec(new byte[64], alg));
    }
    int hLen = mac.getMacLength();
    int blocks = (dkLen + hLen - 1) / hLen;
    byte[] out = new byte[blocks * hLen];
    byte[] intBuf = new byte[4];
    for (int i = 1; i <= blocks; i++) {
      intBuf[0] = (byte) (i >>> 24);
      intBuf[1] = (byte) (i >>> 16);
      intBuf[2] = (byte) (i >>> 8);
      intBuf[3] = (byte) i;
      mac.update(salt);
      byte[] u = mac.doFinal(intBuf);
      byte[] t = Arrays.copyOf(u, hLen);
      for (int j = 2; j <= iterations; j++) {
        u = mac.doFinal(u);
        for (int k = 0; k < hLen; k++) t[k] ^= u[k];
      }
      System.arraycopy(t, 0, out, (i - 1) * hLen, hLen);
    }
    return Arrays.copyOf(out, dkLen);
  }

  private static byte[][] prepareAesOldMtp(byte[] authKey, byte[] msgKey) throws Exception {
    int x = 8; // local encrypt/decrypt uses send=false -> x=8
    MessageDigest sha1 = MessageDigest.getInstance("SHA-1");

    sha1.reset();
    sha1.update(msgKey, 0, 16);
    sha1.update(authKey, x, 32);
    byte[] shaA = sha1.digest();

    sha1.reset();
    sha1.update(authKey, 32 + x, 16);
    sha1.update(msgKey, 0, 16);
    sha1.update(authKey, 48 + x, 16);
    byte[] shaB = sha1.digest();

    sha1.reset();
    sha1.update(authKey, 64 + x, 32);
    sha1.update(msgKey, 0, 16);
    byte[] shaC = sha1.digest();

    sha1.reset();
    sha1.update(msgKey, 0, 16);
    sha1.update(authKey, 96 + x, 32);
    byte[] shaD = sha1.digest();

    byte[] aesKey = new byte[32];
    System.arraycopy(shaA, 0, aesKey, 0, 8);
    System.arraycopy(shaB, 8, aesKey, 8, 12);
    System.arraycopy(shaC, 4, aesKey, 20, 12);

    byte[] aesIv = new byte[32];
    System.arraycopy(shaA, 8, aesIv, 0, 12);
    System.arraycopy(shaB, 0, aesIv, 12, 8);
    System.arraycopy(shaC, 16, aesIv, 20, 4);
    System.arraycopy(shaD, 0, aesIv, 24, 8);

    return new byte[][]{aesKey, aesIv};
  }

  private static byte[] encryptLocal(byte[] plain, byte[] key256) throws Exception {
    int dataLen = 4 + plain.length;
    int paddedLen = (dataLen + 15) & ~15;
    byte[] buf = new byte[paddedLen];
    ByteBuffer.wrap(buf, 0, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(dataLen);
    System.arraycopy(plain, 0, buf, 4, plain.length);
    if (paddedLen > dataLen) {
      byte[] pad = new byte[paddedLen - dataLen];
      SRND.nextBytes(pad);
      System.arraycopy(pad, 0, buf, dataLen, pad.length);
    }
    MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
    sha1.update(buf, 0, dataLen);
    byte[] msgKey = Arrays.copyOf(sha1.digest(), 16);

    byte[][] kv = prepareAesOldMtp(key256, msgKey);
    byte[] enc = aesIge(buf, kv[0], kv[1], true);

    byte[] out = new byte[16 + enc.length];
    System.arraycopy(msgKey, 0, out, 0, 16);
    System.arraycopy(enc, 0, out, 16, enc.length);
    return out;
  }

  private static byte[] decryptLocal(byte[] encrypted, byte[] key256) {
    try {
      if (encrypted == null || encrypted.length < 32 || ((encrypted.length - 16) % 16) != 0) return null;
      byte[] msgKey = Arrays.copyOfRange(encrypted, 0, 16);
      byte[] body = Arrays.copyOfRange(encrypted, 16, encrypted.length);
      byte[][] kv = prepareAesOldMtp(key256, msgKey);
      byte[] dec = aesIge(body, kv[0], kv[1], false);

      int dataLen = ByteBuffer.wrap(dec, 0, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
      if (dataLen < 4 || dataLen > dec.length || (dec.length - dataLen) >= 16) return null;

      MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
      sha1.update(dec, 0, dataLen);
      byte[] checkKey = Arrays.copyOf(sha1.digest(), 16);
      if (!Arrays.equals(msgKey, checkKey)) return null;

      return Arrays.copyOfRange(dec, 4, dataLen);
    } catch (Throwable ignored) {
      return null;
    }
  }

  private static byte[] aesIge(byte[] data, byte[] key, byte[] iv, boolean encrypt) throws Exception {
    Cipher cipher = Cipher.getInstance("AES/ECB/NoPadding");
    cipher.init(encrypt ? Cipher.ENCRYPT_MODE : Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"));
    byte[] out = new byte[data.length];
    byte[] iv1 = Arrays.copyOfRange(iv, 0, 16);
    byte[] iv2 = Arrays.copyOfRange(iv, 16, 32);
    byte[] tmp = new byte[16];
    byte[] blk = new byte[16];
    for (int off = 0; off < data.length; off += 16) {
      System.arraycopy(data, off, blk, 0, 16);
      if (encrypt) {
        for (int i = 0; i < 16; i++) tmp[i] = (byte) (blk[i] ^ iv1[i]);
        byte[] enc = cipher.doFinal(tmp);
        for (int i = 0; i < 16; i++) enc[i] = (byte) (enc[i] ^ iv2[i]);
        System.arraycopy(enc, 0, out, off, 16);
        System.arraycopy(enc, 0, iv1, 0, 16);
        System.arraycopy(blk, 0, iv2, 0, 16);
      } else {
        for (int i = 0; i < 16; i++) tmp[i] = (byte) (blk[i] ^ iv2[i]);
        byte[] dec = cipher.doFinal(tmp);
        for (int i = 0; i < 16; i++) dec[i] = (byte) (dec[i] ^ iv1[i]);
        System.arraycopy(dec, 0, out, off, 16);
        System.arraycopy(blk, 0, iv1, 0, 16);
        System.arraycopy(dec, 0, iv2, 0, 16);
      }
    }
    return out;
  }

  private static long calcAuthKeyId(byte[] key256) throws Exception {
    byte[] sha = MessageDigest.getInstance("SHA-1").digest(key256);
    return ByteBuffer.wrap(sha, 12, 8).order(ByteOrder.LITTLE_ENDIAN).getLong();
  }

  // ===== BINARY STREAM HELPERS =====

  private static byte[] readAllBytes(File f) throws Exception {
    try (FileInputStream fis = new FileInputStream(f)) {
      ByteArrayOutputStream bos = new ByteArrayOutputStream((int) f.length());
      byte[] buf = new byte[4096];
      int r;
      while ((r = fis.read(buf)) != -1) bos.write(buf, 0, r);
      return bos.toByteArray();
    }
  }

  private static boolean readTlBool(ByteBuffer bb) {
    return bb.getInt() == TL_BOOL_TRUE;
  }

  private static void writeTlBool(OutputStream os, boolean v) throws Exception {
    writeInt32LE(os, v ? TL_BOOL_TRUE : TL_BOOL_FALSE);
  }

  private static String readTlString(ByteBuffer bb) {
    int first = bb.get() & 0xFF;
    int len;
    int header;
    if (first < 254) {
      len = first;
      header = 1;
    } else {
      int b1 = bb.get() & 0xFF;
      int b2 = bb.get() & 0xFF;
      int b3 = bb.get() & 0xFF;
      len = b1 | (b2 << 8) | (b3 << 16);
      header = 4;
    }
    byte[] str = new byte[len];
    bb.get(str);
    int pad = (4 - ((header + len) % 4)) % 4;
    if (pad > 0) bb.position(bb.position() + pad);
    return new String(str, StandardCharsets.UTF_8);
  }

  private static void writeTlString(OutputStream os, String s) throws Exception {
    byte[] b = s != null ? s.getBytes(StandardCharsets.UTF_8) : new byte[0];
    int len = b.length;
    int header;
    if (len < 254) {
      os.write(len);
      header = 1;
    } else {
      os.write(254);
      os.write(len & 0xFF);
      os.write((len >>> 8) & 0xFF);
      os.write((len >>> 16) & 0xFF);
      header = 4;
    }
    os.write(b);
    int pad = (4 - ((header + len) % 4)) % 4;
    for (int i = 0; i < pad; i++) os.write(0);
  }

  private static byte[] readQByteArray(ByteBuffer bb) {
    if (bb.remaining() < 4) return null;
    int len = bb.getInt();
    if (len < 0) return new byte[0];
    if (len > bb.remaining()) return null;
    byte[] b = new byte[len];
    bb.get(b);
    return b;
  }

  private static void writeQByteArray(OutputStream os, byte[] b) throws Exception {
    if (b == null) {
      writeInt32BE(os, -1);
      return;
    }
    writeInt32BE(os, b.length);
    os.write(b);
  }

  private static void writeInt32LE(OutputStream os, int v) throws Exception {
    os.write(v & 0xFF);
    os.write((v >>> 8) & 0xFF);
    os.write((v >>> 16) & 0xFF);
    os.write((v >>> 24) & 0xFF);
  }

  private static void writeInt64LE(OutputStream os, long v) throws Exception {
    for (int i = 0; i < 8; i++) os.write((int) ((v >>> (i * 8)) & 0xFF));
  }

  private static void writeInt32BE(OutputStream os, int v) throws Exception {
    os.write((v >>> 24) & 0xFF);
    os.write((v >>> 16) & 0xFF);
    os.write((v >>> 8) & 0xFF);
    os.write(v & 0xFF);
  }

  private static void writeInt64BE(OutputStream os, long v) throws Exception {
    for (int i = 7; i >= 0; i--) os.write((int) ((v >>> (i * 8)) & 0xFF));
  }
}
