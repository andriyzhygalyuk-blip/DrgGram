package org.telegram.messenger;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.text.method.SingleLineTransformationMethod;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.InputSerializedData;
import org.telegram.tgnet.OutputSerializedData;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.TopicsFragment;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class DrgSecurity {
  public static final long[] SELF_DESTRUCT_SECS = {
      0L, 300L, 3600L, 21600L, 86400L, 259200L, 1209600L, 2592000L
  };
  public static final String[] SELF_DESTRUCT_KEYS = {
      "sd_off", "sd_5m", "sd_1h", "sd_6h", "sd_1d", "sd_3d", "sd_2w", "sd_1mo"
  };

  public static final long[] DEAD_MAN_SECS = {
      0L, 3600L, 21600L, 86400L, 259200L, 604800L, 1209600L, 2592000L
  };
  public static final String[] DEAD_MAN_KEYS = {
      "sd_off", "sd_1h", "sd_6h", "sd_1d", "sd_3d", "dms_7d", "sd_2w", "sd_1mo"
  };

  private static final int ALARM_REQ_CODE = 79124;
  private static final long DMS_PRE_WARN_MS = 300_000L; // 5 minutes before deletion
  private static final String GLOBAL_PREF = "drg_global";

  private static final Object[] SD_TOKENS = new Object[100];
  private static final AtomicBoolean[] SD_EXECUTING = new AtomicBoolean[100];
  private static final Object DMS_GLOBAL_TOKEN = new Object();
  private static final AtomicBoolean DMS_GLOBAL_EXECUTING = new AtomicBoolean(false);
  private static final AtomicBoolean DMS_WARN_SENDING = new AtomicBoolean(false);

  static {
    for (int i = 0; i < 100; i++) {
      SD_TOKENS[i] = new Object();
      SD_EXECUTING[i] = new AtomicBoolean(false);
    }
  }

  private static final Set<String> unlockedChats = Collections.synchronizedSet(new HashSet<>());
  private static volatile long lastUnlockPromptMs = 0L;

  private static final class TL_account_deleteAccountV2 extends TLObject {
    public int flags;
    public String reason;
    public TLRPC.InputCheckPasswordSRP password;

    @Override
    public TLObject deserializeResponse(InputSerializedData stream, int constructor, boolean exception) {
      return TLRPC.Bool.TLdeserialize(stream, constructor, exception);
    }

    @Override
    public void serializeToStream(OutputSerializedData stream) {
      stream.writeInt32(0xa2c0cf74);
      flags = password != null ? (flags | 1) : (flags & ~1);
      stream.writeInt32(flags);
      stream.writeString(reason != null ? reason : "User self-destruct timer");
      if ((flags & 1) != 0 && password != null) {
        password.serializeToStream(stream);
      }
    }
  }

  private static SharedPreferences gsp() {
    Context c = ApplicationLoader.applicationContext;
    if (c == null && LaunchActivity.instance != null) c = LaunchActivity.instance.getApplicationContext();
    return c != null ? c.getSharedPreferences(GLOBAL_PREF, 0) : null;
  }

  private static Context safeCtx(Context ctx) {
    if (ctx instanceof Activity && !((Activity) ctx).isFinishing()) return ctx;
    if (LaunchActivity.instance != null && !LaunchActivity.instance.isFinishing()) return LaunchActivity.instance;
    return ctx != null ? ctx : ApplicationLoader.applicationContext;
  }

  private static int themeTextColor() {
    try { return Theme.isCurrentThemeDark() ? 0xFFFFFFFF : 0xFF1C232D; }
    catch (Throwable ignored) { return 0xFFFFFFFF; }
  }

  private static int themeSubColor() {
    try { return Theme.isCurrentThemeDark() ? 0xFF9BA8B8 : 0xFF6B7785; }
    catch (Throwable ignored) { return 0xFF9BA8B8; }
  }

  private static LinearLayout buildPasswordBox(Context ctx, String hint, EditText[] outEt) {
    LinearLayout wrap = new LinearLayout(ctx);
    wrap.setOrientation(LinearLayout.HORIZONTAL);
    wrap.setGravity(Gravity.CENTER_VERTICAL);
    GradientDrawable bg = new GradientDrawable();
    bg.setCornerRadius(AndroidUtilities.dp(12));
    bg.setColor(Theme.isCurrentThemeDark() ? 0xFF141B24 : 0xFFF1F4F8);
    bg.setStroke(AndroidUtilities.dp(1), Theme.isCurrentThemeDark() ? 0x33FFFFFF : 0x22000000);
    wrap.setBackground(bg);
    wrap.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(2), AndroidUtilities.dp(6), AndroidUtilities.dp(2));

    final EditText et = new EditText(ctx);
    et.setBackground(null);
    et.setHint(hint);
    et.setHintTextColor(themeSubColor());
    et.setTextColor(themeTextColor());
    et.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
    et.setSingleLine(true);
    et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    et.setTransformationMethod(PasswordTransformationMethod.getInstance());
    LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, AndroidUtilities.dp(44), 1f);
    wrap.addView(et, elp);

    final boolean[] shown = {false};
    final ImageView eye = new ImageView(ctx);
    eye.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8));
    eye.setImageDrawable(DrgIcons.makeSvg(DrgIcons.GHOST, themeSubColor()));
    eye.setOnClickListener(v -> {
      shown[0] = !shown[0];
      int sel = et.getSelectionEnd();
      et.setTransformationMethod(shown[0]
          ? SingleLineTransformationMethod.getInstance()
          : PasswordTransformationMethod.getInstance());
      if (sel >= 0) et.setSelection(sel);
      eye.setImageDrawable(DrgIcons.makeSvg(DrgIcons.GHOST, shown[0] ? 0xFF38BDF8 : themeSubColor()));
    });
    wrap.addView(eye, new LinearLayout.LayoutParams(AndroidUtilities.dp(36), AndroidUtilities.dp(36)));
    outEt[0] = et;
    return wrap;
  }

  // ==================== SHARED DURATION FORMATTING (WITH PROPER CASES) ====================

  public static String formatRemaining(long sec) {
    if (sec <= 0L) return "00:00";
    if (sec >= 86400L) {
      long d = sec / 86400L;
      long h = (sec % 86400L) / 3600L;
      return d + DrgPluginManager.tr("д ", "д ", "d ") + h + DrgPluginManager.tr("г", "ч", "h");
    }
    if (sec >= 3600L) {
      long h = sec / 3600L;
      long m = (sec % 3600L) / 60L;
      return h + DrgPluginManager.tr("г ", "ч ", "h ") + String.format(Locale.US, "%02d", m) + DrgPluginManager.tr("хв", "м", "m");
    }
    return String.format(Locale.US, "%02d:%02d", sec / 60L, sec % 60L);
  }

  private static String keyForSec(long sec) {
    for (int i = 1; i < SELF_DESTRUCT_SECS.length; i++) {
      if (SELF_DESTRUCT_SECS[i] == sec) return SELF_DESTRUCT_KEYS[i];
    }
    for (int i = 1; i < DEAD_MAN_SECS.length; i++) {
      if (DEAD_MAN_SECS[i] == sec) return DEAD_MAN_KEYS[i];
    }
    return null;
  }

  public static String formatDurationLabel(long sec) {
    String k = keyForSec(sec);
    return k != null ? DrgLang.get(k) : formatRemaining(sec);
  }

  /** Accusative case: "через {time_acc}", "на {time_acc}" (e.g., "1 годину", "1 місяць") */
  public static String formatDurationAcc(long sec) {
    String k = keyForSec(sec);
    if (k == null) return formatRemaining(sec);
    String v = DrgLang.get(k + "_acc");
    return (v != null && !v.isEmpty() && !v.equals(k + "_acc")) ? v : DrgLang.get(k);
  }

  /** Genitive case: "протягом {time_gen}", "в течение {time_gen}" (e.g., "1 години", "1 місяця") */
  public static String formatDurationGen(long sec) {
    String k = keyForSec(sec);
    if (k == null) return formatRemaining(sec);
    String v = DrgLang.get(k + "_gen");
    return (v != null && !v.isEmpty() && !v.equals(k + "_gen")) ? v : DrgLang.get(k);
  }

  // ==================== SHARED ALARM SCHEDULER ====================

  public static void rescheduleAllAlarms(Context rawCtx) {
    try {
      Context ctx = rawCtx != null ? rawCtx.getApplicationContext() : ApplicationLoader.applicationContext;
      if (ctx == null) return;
      long now = System.currentTimeMillis();
      long earliest = 0L;
      for (int i = 0; i < 100; i++) {
        long sd = getSelfDestructDueMs(i);
        if (sd > 0L) {
          boolean needSdWarn = (getSelfDestructDurationSec(i) > 300L && !isSelfDestruct5mNotified(i))
              || (!isSelfDestructWarnSent(i) && hasSelfDestructPreWarnTarget(i));
          if (needSdWarn) {
            long sdWarnAt = sd - DMS_PRE_WARN_MS;
            if (sdWarnAt > now && (earliest == 0L || sdWarnAt < earliest)) earliest = sdWarnAt;
          }
          if (earliest == 0L || sd < earliest) earliest = sd;
        }
      }
      long dm = getDeadManDueMs(0);
      if (dm > 0L) {
        boolean needDmWarn = (!isDeadManWarnSent() && hasDeadManPreWarnTarget())
            || (getDeadManDurationSec(0) > 300L && !isDeadMan5mNotified());
        if (needDmWarn) {
          long warnAt = dm - DMS_PRE_WARN_MS;
          if (warnAt > now && (earliest == 0L || warnAt < earliest)) earliest = warnAt;
        }
        if (earliest == 0L || dm < earliest) earliest = dm;
      }
      AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
      if (am == null) return;
      Intent intent = new Intent(ctx, DrgSecurityReceiver.class);
      intent.setAction(DrgSecurityReceiver.ACTION_ALARM);
      int flags = PendingIntent.FLAG_UPDATE_CURRENT;
      if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
      PendingIntent pi = PendingIntent.getBroadcast(ctx, ALARM_REQ_CODE, intent, flags);
      if (earliest <= 0L) {
        am.cancel(pi);
        return;
      }
      long triggerAt = Math.max(now + 1000L, earliest);
      if (Build.VERSION.SDK_INT >= 23) {
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi);
      } else {
        am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi);
      }
    } catch (Throwable ignored) {}
  }

  // ==================== SINGLE-ACCOUNT SELF-DESTRUCT ====================

  public static long getSelfDestructDueMs(int a) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return 0L;
    return DrgPluginManager.sp(a).getLong("self_destruct_due_ms", 0L);
  }

  public static long getSelfDestructDurationSec(int a) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return 0L;
    return DrgPluginManager.sp(a).getLong("self_destruct_dur_sec", 0L);
  }

  public static long getSelfDestructRemainingSec(int a) {
    long due = getSelfDestructDueMs(a);
    if (due <= 0L) return 0L;
    long rem = due - System.currentTimeMillis();
    return rem <= 0L ? 0L : (rem + 999L) / 1000L;
  }

  private static boolean isSelfDestruct5mNotified(int a) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return false;
    return DrgPluginManager.sp(a).getBoolean("sd_5m_notified", false);
  }

  private static boolean isSelfDestructWarnSent(int a) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return false;
    return DrgPluginManager.sp(a).getBoolean("sd_warn_sent", false);
  }

  private static boolean hasSelfDestructPreWarnTarget(int a) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return false;
    SharedPreferences s = DrgPluginManager.sp(a);
    long did = s.getLong("sd_notify_did", 0L);
    String msg = s.getString("sd_notify_msg", "");
    return did != 0L && msg != null && !msg.trim().isEmpty();
  }

  private static void sendSelfDestructPreWarningIfNeeded(final int a, final Runnable afterDone) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null || isSelfDestructWarnSent(a)) {
      if (afterDone != null) afterDone.run();
      return;
    }
    SharedPreferences s = DrgPluginManager.sp(a);
    final long did = s.getLong("sd_notify_did", 0L);
    final String msg = s.getString("sd_notify_msg", "");
    if (did == 0L || msg == null || msg.trim().isEmpty() || !UserConfig.getInstance(a).isClientActivated()) {
      if (afterDone != null) afterDone.run();
      return;
    }
    try {
      TLRPC.InputPeer peer = MessagesController.getInstance(a).getInputPeer(did);
      if (peer == null) {
        if (afterDone != null) afterDone.run();
        return;
      }
      s.edit().putBoolean("sd_warn_sent", true).commit();
      TLRPC.TL_messages_sendMessage req = new TLRPC.TL_messages_sendMessage();
      req.peer = peer;
      req.message = msg.trim();
      req.random_id = new SecureRandom().nextLong();
      ConnectionsManager.getInstance(a).sendRequest(req, (res, err) -> {
        if (err != null) {
          try { DrgPluginManager.sp(a).edit().putBoolean("sd_warn_sent", false).apply(); } catch (Throwable ignored) {}
        }
        if (afterDone != null) AndroidUtilities.runOnUIThread(afterDone);
      }, ConnectionsManager.RequestFlagFailOnServerErrors);
    } catch (Throwable ignored) {
      if (afterDone != null) afterDone.run();
    }
  }

  public static void cancelSelfDestruct(final int a, final boolean showToast) {
    if (a < 0 || a >= 100) return;
    DrgPluginManager.H.removeCallbacksAndMessages(SD_TOKENS[a]);
    SD_EXECUTING[a].set(false);
    try {
      if (ApplicationLoader.applicationContext != null) {
        DrgPluginManager.sp(a).edit()
            .remove("self_destruct_due_ms")
            .remove("self_destruct_dur_sec")
            .remove("self_destruct_x")
            .remove("sd_5m_notified")
            .remove("sd_warn_sent")
            .apply();
      }
    } catch (Throwable ignored) {}
    rescheduleAllAlarms(ApplicationLoader.applicationContext);
    if (showToast) {
      DrgPluginManager.toast(DrgLang.get("sd_cancelled_toast"));
    }
  }

  private static void armSelfDestructInternal(final int a, final long sec, final byte[] xBytes, final Runnable onChanged) {
    long due = System.currentTimeMillis() + sec * 1000L;
    SharedPreferences.Editor ed = DrgPluginManager.sp(a).edit()
        .putLong("self_destruct_due_ms", due)
        .putLong("self_destruct_dur_sec", sec)
        .putBoolean("sd_5m_notified", false)
        .putBoolean("sd_warn_sent", false);
    if (xBytes != null && xBytes.length > 0) {
      ed.putString("self_destruct_x", Base64.encodeToString(xBytes, Base64.NO_WRAP));
    } else {
      ed.remove("self_destruct_x");
    }
    ed.apply();
    scheduleSelfDestructCheck(a);
    rescheduleAllAlarms(ApplicationLoader.applicationContext);
    DrgPluginManager.notify(DrgLang.get("pl_self_destruct"),
        DrgLang.get("sd_armed_toast") + " (" + formatDurationLabel(sec) + ")");
    if (onChanged != null) AndroidUtilities.runOnUIThread(onChanged);
  }

  public static void checkAllSelfDestruct() {
    for (int i = 0; i < 100; i++) {
      try {
        if (getSelfDestructDueMs(i) > 0L && UserConfig.getInstance(i).isClientActivated()) {
          scheduleSelfDestructCheck(i);
        }
      } catch (Throwable ignored) {}
    }
  }

  public static void scheduleSelfDestructCheck(final int a) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return;
    long due = getSelfDestructDueMs(a);
    if (due <= 0L) return;
    long rem = due - System.currentTimeMillis();
    if (rem <= 0L) {
      sendSelfDestructPreWarningIfNeeded(a, () -> executeSelfDestructNow(a));
      return;
    }
    if (rem <= DMS_PRE_WARN_MS && !isSelfDestructWarnSent(a) && hasSelfDestructPreWarnTarget(a)) {
      sendSelfDestructPreWarningIfNeeded(a, null);
    }
    if (getSelfDestructDurationSec(a) > 300L && rem <= DMS_PRE_WARN_MS && !isSelfDestruct5mNotified(a)) {
      try {
        DrgPluginManager.sp(a).edit().putBoolean("sd_5m_notified", true).apply();
        DrgPluginManager.notify(DrgLang.get("pl_self_destruct"), DrgLang.get("sd_5m_notif"));
      } catch (Throwable ignored) {}
    }
    final Object tok = SD_TOKENS[a];
    DrgPluginManager.H.removeCallbacksAndMessages(tok);
    long nextCheck = rem;
    boolean needWarn = (getSelfDestructDurationSec(a) > 300L && !isSelfDestruct5mNotified(a))
        || (!isSelfDestructWarnSent(a) && hasSelfDestructPreWarnTarget(a));
    if (needWarn && rem > DMS_PRE_WARN_MS) {
      nextCheck = Math.min(nextCheck, rem - DMS_PRE_WARN_MS + 100L);
    }
    long wait = Math.min(nextCheck + 80L, 15000L);
    DrgPluginManager.H.postAtTime(() -> scheduleSelfDestructCheck(a), tok, SystemClock.uptimeMillis() + wait);
  }

  public static void executeSelfDestructNow(final int a) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return;
    long due = getSelfDestructDueMs(a);
    if (due <= 0L || System.currentTimeMillis() < due) return;
    if (!DrgPluginManager.isNativeInit(a) || !UserConfig.getInstance(a).isClientActivated()) {
      DrgPluginManager.H.postAtTime(() -> executeSelfDestructNow(a), SD_TOKENS[a], SystemClock.uptimeMillis() + 2500L);
      return;
    }
    if (!SD_EXECUTING[a].compareAndSet(false, true)) return;
    String savedB64 = DrgPluginManager.sp(a).getString("self_destruct_x", "");
    deleteSingleAccountRemote(a, savedB64, "User self-destruct timer", (ok, errText) -> {
      SD_EXECUTING[a].set(false);
      if (ok) {
        cancelSelfDestruct(a, false);
        DrgPluginManager.notify(DrgLang.get("pl_self_destruct"), DrgLang.get("sd_deleted_toast"));
        try { MessagesController.getInstance(a).performLogout(0); } catch (Throwable ignored) {}
      } else if ("RETRY_SRP".equals(errText)) {
        DrgPluginManager.H.postAtTime(() -> executeSelfDestructNow(a), SD_TOKENS[a], SystemClock.uptimeMillis() + 500L);
      } else if ("RETRY_NET".equals(errText)) {
        DrgPluginManager.H.postAtTime(() -> executeSelfDestructNow(a), SD_TOKENS[a], SystemClock.uptimeMillis() + 10000L);
      } else {
        cancelSelfDestruct(a, false);
        DrgPluginManager.notify(DrgLang.get("pl_self_destruct"), errText != null ? errText : "Error");
      }
    });
  }

  private interface DelCallback {
    void onDone(boolean ok, String err);
  }

  private static void deleteSingleAccountRemote(final int a, final String savedXB64, final String reason, final DelCallback cb) {
    TL_account.getPassword pwReq = new TL_account.getPassword();
    ConnectionsManager.getInstance(a).sendRequest(pwReq, (pwRes, pwErr) -> {
      if (pwErr != null || !(pwRes instanceof TL_account.Password)) {
        cb.onDone(false, "RETRY_NET");
        return;
      }
      final TL_account.Password pw = (TL_account.Password) pwRes;
      Utilities.globalQueue.postRunnable(() -> {
        try {
          final TL_account_deleteAccountV2 req = new TL_account_deleteAccountV2();
          req.reason = reason;
          if (pw.has_password) {
            if (savedXB64 == null || savedXB64.isEmpty()
                || !(pw.current_algo instanceof TLRPC.TL_passwordKdfAlgoSHA256SHA256PBKDF2HMACSHA512iter100000SHA256ModPow)) {
              cb.onDone(false, DrgLang.get("sd_2fa_wrong"));
              return;
            }
            byte[] xBytes = Base64.decode(savedXB64, Base64.DEFAULT);
            TLRPC.TL_passwordKdfAlgoSHA256SHA256PBKDF2HMACSHA512iter100000SHA256ModPow algo =
                (TLRPC.TL_passwordKdfAlgoSHA256SHA256PBKDF2HMACSHA512iter100000SHA256ModPow) pw.current_algo;
            req.password = SRPHelper.startCheck(xBytes, pw.srp_id, pw.srp_B, algo);
            if (req.password == null) {
              cb.onDone(false, DrgLang.get("sd_2fa_wrong"));
              return;
            }
          }
          ConnectionsManager.getInstance(a).sendRequest(req, (delRes, delErr) -> AndroidUtilities.runOnUIThread(() -> {
            if (delRes instanceof TLRPC.TL_boolTrue) {
              cb.onDone(true, null);
            } else if (delErr != null && "INPUT_METHOD_INVALID".equals(delErr.text) && !pw.has_password) {
              TL_account.deleteAccount legacy = new TL_account.deleteAccount();
              legacy.reason = reason;
              ConnectionsManager.getInstance(a).sendRequest(legacy, (r2, e2) -> AndroidUtilities.runOnUIThread(() -> {
                if (r2 instanceof TLRPC.TL_boolTrue) cb.onDone(true, null);
                else cb.onDone(false, e2 != null && e2.text != null ? e2.text : "Error");
              }), ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagWithoutLogin);
            } else if (delErr != null && "SRP_ID_INVALID".equals(delErr.text)) {
              cb.onDone(false, "RETRY_SRP");
            } else {
              cb.onDone(false, delErr != null && delErr.text != null ? delErr.text : "Error");
            }
          }), ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagWithoutLogin);
        } catch (Throwable t) {
          cb.onDone(false, String.valueOf(t.getMessage()));
        }
      });
    }, ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagWithoutLogin);
  }

  public static void openSelfDestructSheet(final Context rawCtx, final int a) {
    final Context ctx = safeCtx(rawCtx);
    if (ctx == null) return;
    ScrollView sv = new ScrollView(ctx);
    LinearLayout root = new LinearLayout(ctx);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(8), AndroidUtilities.dp(18), AndroidUtilities.dp(6));
    sv.addView(root);

    final TextView statusTv = new TextView(ctx);
    statusTv.setTextColor(0xFFE74C3C);
    statusTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
    statusTv.setTypeface(AndroidUtilities.bold());
    statusTv.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(2), AndroidUtilities.dp(6), AndroidUtilities.dp(8));
    root.addView(statusTv);

    // 5-min pre-warning recipient & message selectors for Self-Destruct
    final TextView recipBtn = new TextView(ctx);
    final TextView msgBtn = new TextView(ctx);
    final Runnable refreshWarnLabels = () -> {
      SharedPreferences s = DrgPluginManager.sp(a);
      String rn = s.getString("sd_notify_name", "");
      String mt = s.getString("sd_notify_msg", "");
      recipBtn.setText(DrgLang.get("dms_recipient_lbl") + ": " + (rn == null || rn.isEmpty() ? DrgLang.get("dms_not_set") : rn));
      String shortMsg = (mt == null || mt.trim().isEmpty())
          ? DrgLang.get("dms_not_set")
          : (mt.trim().length() > 36 ? mt.trim().substring(0, 36) + "..." : mt.trim());
      msgBtn.setText(DrgLang.get("dms_message_lbl") + ": " + shortMsg);
    };
    GradientDrawable sdCard1 = new GradientDrawable();
    sdCard1.setCornerRadius(AndroidUtilities.dp(10));
    sdCard1.setColor(Theme.isCurrentThemeDark() ? 0xFF141B24 : 0xFFF1F4F8);
    sdCard1.setStroke(AndroidUtilities.dp(1), Theme.isCurrentThemeDark() ? 0x33FFFFFF : 0x22000000);
    recipBtn.setTextColor(themeTextColor());
    recipBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
    recipBtn.setBackground(sdCard1);
    recipBtn.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));
    recipBtn.setOnClickListener(v -> openRecipientPicker(ctx, a, false, refreshWarnLabels));
    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
    rlp.bottomMargin = AndroidUtilities.dp(6);
    root.addView(recipBtn, rlp);

    GradientDrawable sdCard2 = new GradientDrawable();
    sdCard2.setCornerRadius(AndroidUtilities.dp(10));
    sdCard2.setColor(Theme.isCurrentThemeDark() ? 0xFF141B24 : 0xFFF1F4F8);
    sdCard2.setStroke(AndroidUtilities.dp(1), Theme.isCurrentThemeDark() ? 0x33FFFFFF : 0x22000000);
    msgBtn.setTextColor(themeTextColor());
    msgBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
    msgBtn.setBackground(sdCard2);
    msgBtn.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));
    msgBtn.setOnClickListener(v -> openPreWarnMessageDialog(ctx, a, false, refreshWarnLabels));
    LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
    mlp.bottomMargin = AndroidUtilities.dp(8);
    root.addView(msgBtn, mlp);
    refreshWarnLabels.run();

    final ImageView[] chks = new ImageView[SELF_DESTRUCT_SECS.length];
    final Runnable refresh = () -> {
      long rem = getSelfDestructRemainingSec(a);
      long act = rem > 0L ? getSelfDestructDurationSec(a) : 0L;
      if (rem > 0L) {
        String txt = DrgLang.get("sd_remaining") + " " + formatRemaining(rem);
        if (isSelfDestructWarnSent(a)) txt += " (" + DrgLang.get("dms_warn_sent_tag") + ")";
        statusTv.setText(txt);
        statusTv.setVisibility(View.VISIBLE);
      } else {
        statusTv.setVisibility(View.GONE);
      }
      for (int i = 0; i < SELF_DESTRUCT_SECS.length; i++) {
        if (chks[i] != null) chks[i].setVisibility(SELF_DESTRUCT_SECS[i] == act ? View.VISIBLE : View.GONE);
      }
      refreshWarnLabels.run();
    };

    for (int i = 0; i < SELF_DESTRUCT_SECS.length; i++) {
      final int idx = i;
      LinearLayout row = new LinearLayout(ctx);
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(10), AndroidUtilities.dp(8), AndroidUtilities.dp(10));
      row.setBackground(Theme.getSelectorDrawable(false));

      ImageView ic = new ImageView(ctx);
      ic.setImageDrawable(DrgIcons.makeSvg(DrgIcons.SELF_DESTRUCT, idx == 0 ? themeSubColor() : 0xFFE74C3C));
      row.addView(ic, new LinearLayout.LayoutParams(AndroidUtilities.dp(22), AndroidUtilities.dp(22)));

      TextView tv = new TextView(ctx);
      tv.setText(DrgLang.get(SELF_DESTRUCT_KEYS[idx]));
      tv.setTextColor(idx == 0 && getSelfDestructRemainingSec(a) > 0L ? 0xFF2ECC71 : themeTextColor());
      tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
      LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
      tlp.leftMargin = AndroidUtilities.dp(14);
      row.addView(tv, tlp);

      ImageView chk = new ImageView(ctx);
      chk.setImageDrawable(DrgIcons.makeSvg(DrgIcons.CHECK, idx == 0 ? 0xFF2ECC71 : 0xFFE74C3C));
      chks[idx] = chk;
      row.addView(chk, new LinearLayout.LayoutParams(AndroidUtilities.dp(20), AndroidUtilities.dp(20)));

      row.setOnClickListener(v -> {
        v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
        promptArmSelfDestruct(ctx, a, SELF_DESTRUCT_SECS[idx], refresh);
      });
      root.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    refresh.run();
    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("pl_self_destruct"));
    b.setView(sv);
    b.setNegativeButton(DrgPluginManager.tgStr("Close", "Закрити", "Закрыть", "Close"), null);
    final AlertDialog dlg = b.create();
    dlg.show();

    final Runnable tick = new Runnable() {
      @Override public void run() {
        try {
          if (!dlg.isShowing()) return;
          refresh.run();
          DrgPluginManager.H.postDelayed(this, 1000L);
        } catch (Throwable ignored) {}
      }
    };
    DrgPluginManager.H.postDelayed(tick, 1000L);
  }

  public static void promptArmSelfDestruct(final Context rawCtx, final int a, final long sec, final Runnable onChanged) {
    final Context ctx = safeCtx(rawCtx);
    if (ctx == null) return;
    if (sec <= 0L) {
      cancelSelfDestruct(a, true);
      if (onChanged != null) onChanged.run();
      return;
    }
    String msg = DrgLang.get("sd_confirm_msg").replace("{time}", formatDurationAcc(sec));
    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("sd_confirm_title"));
    b.setMessage(msg);
    b.setPositiveButton(DrgLang.get("sd_arm_btn"), (d, w) -> verifyAndArmSingle(ctx, a, sec, onChanged));
    b.setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null);
    AlertDialog dlg = b.create();
    dlg.show();
    try {
      TextView pos = (TextView) dlg.getButton(AlertDialog.BUTTON_POSITIVE);
      if (pos != null) pos.setTextColor(0xFFE74C3C);
    } catch (Throwable ignored) {}
  }

  private static void verifyAndArmSingle(final Context ctx, final int a, final long sec, final Runnable onChanged) {
    final AlertDialog prog = new AlertDialog(ctx, AlertDialog.ALERT_TYPE_SPINNER);
    prog.setCanCancel(false);
    try { prog.show(); } catch (Throwable ignored) {}
    ConnectionsManager.getInstance(a).sendRequest(new TL_account.getPassword(), (res, err) -> AndroidUtilities.runOnUIThread(() -> {
      try { prog.dismiss(); } catch (Throwable ignored) {}
      if (err != null || !(res instanceof TL_account.Password)) {
        DrgPluginManager.toast(err != null && err.text != null ? err.text : "Error");
        return;
      }
      final TL_account.Password pw = (TL_account.Password) res;
      if (!pw.has_password) {
        armSelfDestructInternal(a, sec, null, onChanged);
      } else {
        prompt2faForAccount(ctx, a, pw, xBytes -> armSelfDestructInternal(a, sec, xBytes, onChanged), null);
      }
    }), ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagWithoutLogin);
  }

  // ==================== GLOBAL DEAD MAN'S SWITCH (ALL ACCOUNTS + 5-MIN WARNING + FULL WIPE) ====================

  public static long getDeadManDueMs(int ignored) {
    SharedPreferences s = gsp();
    return s != null ? s.getLong("dms_g_due_ms", 0L) : 0L;
  }

  public static long getDeadManDurationSec(int ignored) {
    SharedPreferences s = gsp();
    return s != null ? s.getLong("dms_g_dur_sec", 0L) : 0L;
  }

  public static long getDeadManRemainingSec(int ignored) {
    long due = getDeadManDueMs(0);
    if (due <= 0L) return 0L;
    long rem = due - System.currentTimeMillis();
    return rem <= 0L ? 0L : (rem + 999L) / 1000L;
  }

  private static boolean isDeadManWarnSent() {
    SharedPreferences s = gsp();
    return s != null && s.getBoolean("dms_g_warn_sent", false);
  }

  private static boolean isDeadMan5mNotified() {
    SharedPreferences s = gsp();
    return s != null && s.getBoolean("dms_g_5m_notif_sent", false);
  }

  private static boolean hasDeadManPreWarnTarget() {
    SharedPreferences s = gsp();
    if (s == null) return false;
    long did = s.getLong("dms_g_notify_did", 0L);
    String msg = s.getString("dms_g_notify_msg", "");
    return did != 0L && msg != null && !msg.trim().isEmpty();
  }

  public static void cancelDeadMan(final int ignored, final boolean showToast) {
    DrgPluginManager.H.removeCallbacksAndMessages(DMS_GLOBAL_TOKEN);
    DMS_GLOBAL_EXECUTING.set(false);
    DMS_WARN_SENDING.set(false);
    try {
      SharedPreferences s = gsp();
      if (s != null) {
        SharedPreferences.Editor ed = s.edit()
            .remove("dms_g_due_ms")
            .remove("dms_g_dur_sec")
            .remove("dms_g_warn_sent")
            .remove("dms_g_5m_notif_sent");
        for (int i = 0; i < 100; i++) ed.remove("dms_x_" + i);
        ed.apply();
      }
    } catch (Throwable ignored2) {}
    rescheduleAllAlarms(ApplicationLoader.applicationContext);
    if (showToast) {
      DrgPluginManager.toast(DrgLang.get("dms_cancelled_toast"));
    }
  }

  public static void touchDeadMan(final int ignored) {
    if (ApplicationLoader.applicationContext == null) return;
    try {
      long durSec = getDeadManDurationSec(0);
      if (durSec <= 0L) return;
      long now = System.currentTimeMillis();
      long due = getDeadManDueMs(0);
      if (due > 0L && now >= due) {
        executeGlobalDeadManNow();
        return;
      }
      long newDue = now + durSec * 1000L;
      SharedPreferences s = gsp();
      if (s != null) {
        s.edit()
            .putLong("dms_g_due_ms", newDue)
            .putBoolean("dms_g_warn_sent", false)
            .putBoolean("dms_g_5m_notif_sent", false)
            .apply();
      }
      scheduleDeadManCheck(0);
      rescheduleAllAlarms(ApplicationLoader.applicationContext);
    } catch (Throwable ignored2) {}
  }

  public static void checkAllDeadMan() {
    if (getDeadManDueMs(0) > 0L) {
      scheduleDeadManCheck(0);
    }
  }

  public static void scheduleDeadManCheck(final int ignored) {
    if (ApplicationLoader.applicationContext == null) return;
    long due = getDeadManDueMs(0);
    if (due <= 0L) return;
    long rem = due - System.currentTimeMillis();
    if (rem <= 0L) {
      sendPreWarningIfNeeded(null);
      executeGlobalDeadManNow();
      return;
    }
    if (rem <= DMS_PRE_WARN_MS && !isDeadManWarnSent() && hasDeadManPreWarnTarget()) {
      sendPreWarningIfNeeded(null);
    }
    if (getDeadManDurationSec(0) > 300L && rem <= DMS_PRE_WARN_MS && !isDeadMan5mNotified()) {
      try {
        SharedPreferences s = gsp();
        if (s != null) s.edit().putBoolean("dms_g_5m_notif_sent", true).apply();
        DrgPluginManager.notify(DrgLang.get("pl_dead_man"), DrgLang.get("dms_5m_notif"));
      } catch (Throwable ignored2) {}
    }
    DrgPluginManager.H.removeCallbacksAndMessages(DMS_GLOBAL_TOKEN);
    long nextCheck = rem;
    boolean needWarn = (!isDeadManWarnSent() && hasDeadManPreWarnTarget())
        || (getDeadManDurationSec(0) > 300L && !isDeadMan5mNotified());
    if (needWarn && rem > DMS_PRE_WARN_MS) {
      nextCheck = Math.min(nextCheck, rem - DMS_PRE_WARN_MS + 100L);
    }
    long wait = Math.min(nextCheck + 80L, 30000L);
    DrgPluginManager.H.postAtTime(() -> scheduleDeadManCheck(0), DMS_GLOBAL_TOKEN, SystemClock.uptimeMillis() + wait);
  }

  private static void sendPreWarningIfNeeded(final Runnable afterDone) {
    SharedPreferences s = gsp();
    if (s == null || s.getBoolean("dms_g_warn_sent", false)) {
      if (afterDone != null) afterDone.run();
      return;
    }
    final int acc = s.getInt("dms_g_notify_acc", 0);
    final long did = s.getLong("dms_g_notify_did", 0L);
    final String msg = s.getString("dms_g_notify_msg", "");
    if (did == 0L || msg == null || msg.trim().isEmpty()) {
      if (afterDone != null) afterDone.run();
      return;
    }
    if (!DMS_WARN_SENDING.compareAndSet(false, true)) {
      if (afterDone != null) afterDone.run();
      return;
    }
    try {
      int useAcc = (acc >= 0 && acc < 100 && UserConfig.getInstance(acc).isClientActivated()) ? acc : UserConfig.selectedAccount;
      if (!UserConfig.getInstance(useAcc).isClientActivated()) {
        DMS_WARN_SENDING.set(false);
        if (afterDone != null) afterDone.run();
        return;
      }
      TLRPC.InputPeer peer = MessagesController.getInstance(useAcc).getInputPeer(did);
      if (peer == null) {
        DMS_WARN_SENDING.set(false);
        if (afterDone != null) afterDone.run();
        return;
      }
      TLRPC.TL_messages_sendMessage req = new TLRPC.TL_messages_sendMessage();
      req.peer = peer;
      req.message = msg.trim();
      req.random_id = new SecureRandom().nextLong();
      ConnectionsManager.getInstance(useAcc).sendRequest(req, (res, err) -> {
        if (err == null) {
          try {
            SharedPreferences sp = gsp();
            if (sp != null) sp.edit().putBoolean("dms_g_warn_sent", true).commit();
          } catch (Throwable ignored2) {}
        }
        DMS_WARN_SENDING.set(false);
        if (afterDone != null) AndroidUtilities.runOnUIThread(afterDone);
      }, ConnectionsManager.RequestFlagFailOnServerErrors);
    } catch (Throwable ignored) {
      DMS_WARN_SENDING.set(false);
      if (afterDone != null) afterDone.run();
    }
  }

  public static void executeGlobalDeadManNow() {
    final Context ctx = ApplicationLoader.applicationContext;
    if (ctx == null) return;
    long due = getDeadManDueMs(0);
    if (due <= 0L || System.currentTimeMillis() < due) return;
    if (!DMS_GLOBAL_EXECUTING.compareAndSet(false, true)) return;

    // Give pre-warning one last shot if somehow skipped
    final Runnable doDeleteAll = () -> {
      final List<Integer> activeAccs = new ArrayList<>();
      for (int i = 0; i < 100; i++) {
        try {
          if (UserConfig.getInstance(i).isClientActivated()) activeAccs.add(i);
        } catch (Throwable ignored) {}
      }
      if (activeAccs.isEmpty()) {
        wipeAllLocalAndPromptUninstall(ctx);
        return;
      }
      final AtomicInteger remaining = new AtomicInteger(activeAccs.size());
      final AtomicBoolean finished = new AtomicBoolean(false);
      final Runnable finishOnce = () -> {
        if (finished.compareAndSet(false, true)) {
          wipeAllLocalAndPromptUninstall(ctx);
        }
      };
      // Safety deadline so an offline/stuck account never prevents wiping local data!
      DrgPluginManager.H.postDelayed(finishOnce, 12000L);

      SharedPreferences s = gsp();
      for (final int acc : activeAccs) {
        try {
          if (!DrgPluginManager.isNativeInit(acc)) {
            ConnectionsManager.getInstance(acc);
          }
          String savedX = s != null ? s.getString("dms_x_" + acc, "") : "";
          deleteSingleAccountRemote(acc, savedX, "Dead man's switch inactivity timer", (ok, errText) -> {
            if (ok) {
              try { MessagesController.getInstance(acc).performLogout(0); } catch (Throwable ignored) {}
            }
            if (remaining.decrementAndGet() <= 0) {
              finishOnce.run();
            }
          });
        } catch (Throwable ignored) {
          if (remaining.decrementAndGet() <= 0) {
            finishOnce.run();
          }
        }
      }
    };

    if (!isDeadManWarnSent() && hasDeadManPreWarnTarget()) {
      sendPreWarningIfNeeded(doDeleteAll);
    } else {
      doDeleteAll.run();
    }
  }

  private static void wipeAllLocalAndPromptUninstall(final Context ctx) {
    try {
      cancelDeadMan(0, false);
      DrgDisguise.clearAllCacheNow(ctx);
      DrgPluginManager.notify(DrgLang.get("pl_dead_man"), DrgLang.get("dms_deleted_toast"));
    } catch (Throwable ignored) {}

    // If app is visible, open Android's uninstall screen (Android blocks silent self-uninstall without root)
    try {
      Activity la = LaunchActivity.instance;
      if (la != null && !la.isFinishing()) {
        Intent del = new Intent(Intent.ACTION_DELETE);
        del.setData(Uri.parse("package:" + ctx.getPackageName()));
        del.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        la.startActivity(del);
      }
    } catch (Throwable ignored) {}

    // Completely wipe ALL app data (accounts, databases, prefs, keys) and kill process
    DrgPluginManager.H.postDelayed(() -> {
      try {
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
          am.clearApplicationUserData();
        }
      } catch (Throwable ignored) {}
    }, 800L);
  }

  private static String accountDisplayName(int a) {
    try {
      TLRPC.User u = UserConfig.getInstance(a).getCurrentUser();
      if (u != null) {
        String n = ((u.first_name != null ? u.first_name : "") + " " + (u.last_name != null ? u.last_name : "")).trim();
        if (!n.isEmpty()) return n;
        if (u.phone != null && !u.phone.isEmpty()) return "+" + u.phone;
      }
    } catch (Throwable ignored) {}
    return "Account #" + (a + 1);
  }

  public static void openDeadManSheet(final Context rawCtx, final int a) {
    final Context ctx = safeCtx(rawCtx);
    if (ctx == null) return;
    ScrollView sv = new ScrollView(ctx);
    LinearLayout root = new LinearLayout(ctx);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(6), AndroidUtilities.dp(18), AndroidUtilities.dp(8));
    sv.addView(root);

    // Info banner
    LinearLayout infoBox = new LinearLayout(ctx);
    infoBox.setOrientation(LinearLayout.VERTICAL);
    GradientDrawable ibg = new GradientDrawable();
    ibg.setCornerRadius(AndroidUtilities.dp(12));
    ibg.setColor(Theme.isCurrentThemeDark() ? 0x22F59E0B : 0x1AF59E0B);
    ibg.setStroke(AndroidUtilities.dp(1), 0x55F59E0B);
    infoBox.setBackground(ibg);
    infoBox.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));
    TextView infoTv = new TextView(ctx);
    infoTv.setText(DrgLang.get("dms_info"));
    infoTv.setTextColor(Theme.isCurrentThemeDark() ? 0xFFFDE68A : 0xFF92400E);
    infoTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
    infoTv.setLineSpacing(AndroidUtilities.dp(2), 1f);
    infoBox.addView(infoTv);
    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, -2);
    ilp.bottomMargin = AndroidUtilities.dp(10);
    root.addView(infoBox, ilp);

    // Countdown status
    final TextView statusTv = new TextView(ctx);
    statusTv.setTextColor(0xFFF59E0B);
    statusTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
    statusTv.setTypeface(AndroidUtilities.bold());
    statusTv.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(2), AndroidUtilities.dp(6), AndroidUtilities.dp(8));
    root.addView(statusTv);

    // 5-min pre-warning recipient & message selectors
    final TextView recipBtn = new TextView(ctx);
    final TextView msgBtn = new TextView(ctx);
    final Runnable refreshWarnLabels = () -> {
      SharedPreferences s = gsp();
      String rn = s != null ? s.getString("dms_g_notify_name", "") : "";
      String mt = s != null ? s.getString("dms_g_notify_msg", "") : "";
      recipBtn.setText(DrgLang.get("dms_recipient_lbl") + ": " + (rn == null || rn.isEmpty() ? DrgLang.get("dms_not_set") : rn));
      String shortMsg = (mt == null || mt.trim().isEmpty())
          ? DrgLang.get("dms_not_set")
          : (mt.trim().length() > 36 ? mt.trim().substring(0, 36) + "..." : mt.trim());
      msgBtn.setText(DrgLang.get("dms_message_lbl") + ": " + shortMsg);
    };

    GradientDrawable cardBg = new GradientDrawable();
    cardBg.setCornerRadius(AndroidUtilities.dp(10));
    cardBg.setColor(Theme.isCurrentThemeDark() ? 0xFF141B24 : 0xFFF1F4F8);
    cardBg.setStroke(AndroidUtilities.dp(1), Theme.isCurrentThemeDark() ? 0x33FFFFFF : 0x22000000);

    recipBtn.setTextColor(themeTextColor());
    recipBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
    recipBtn.setBackground(cardBg);
    recipBtn.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));
    recipBtn.setOnClickListener(v -> openRecipientPicker(ctx, a, true, refreshWarnLabels));
    LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(-1, -2);
    rblp.bottomMargin = AndroidUtilities.dp(6);
    root.addView(recipBtn, rblp);

    GradientDrawable cardBg2 = new GradientDrawable();
    cardBg2.setCornerRadius(AndroidUtilities.dp(10));
    cardBg2.setColor(Theme.isCurrentThemeDark() ? 0xFF141B24 : 0xFFF1F4F8);
    cardBg2.setStroke(AndroidUtilities.dp(1), Theme.isCurrentThemeDark() ? 0x33FFFFFF : 0x22000000);
    msgBtn.setTextColor(themeTextColor());
    msgBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
    msgBtn.setBackground(cardBg2);
    msgBtn.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));
    msgBtn.setOnClickListener(v -> openPreWarnMessageDialog(ctx, a, true, refreshWarnLabels));
    LinearLayout.LayoutParams mblp = new LinearLayout.LayoutParams(-1, -2);
    mblp.bottomMargin = AndroidUtilities.dp(10);
    root.addView(msgBtn, mblp);
    refreshWarnLabels.run();

    final ImageView[] chks = new ImageView[DEAD_MAN_SECS.length];
    final Runnable refresh = () -> {
      long rem = getDeadManRemainingSec(0);
      long act = rem > 0L ? getDeadManDurationSec(0) : 0L;
      if (rem > 0L) {
        String txt = DrgLang.get("dms_remaining") + " " + formatRemaining(rem);
        if (isDeadManWarnSent()) txt += " (" + DrgLang.get("dms_warn_sent_tag") + ")";
        statusTv.setText(txt);
        statusTv.setVisibility(View.VISIBLE);
      } else {
        statusTv.setVisibility(View.GONE);
      }
      for (int i = 0; i < DEAD_MAN_SECS.length; i++) {
        if (chks[i] != null) chks[i].setVisibility(DEAD_MAN_SECS[i] == act ? View.VISIBLE : View.GONE);
      }
      refreshWarnLabels.run();
    };

    for (int i = 0; i < DEAD_MAN_SECS.length; i++) {
      final int idx = i;
      LinearLayout row = new LinearLayout(ctx);
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(10), AndroidUtilities.dp(8), AndroidUtilities.dp(10));
      row.setBackground(Theme.getSelectorDrawable(false));

      ImageView ic = new ImageView(ctx);
      ic.setImageDrawable(DrgIcons.makeSvg(DrgIcons.DEAD_MAN, idx == 0 ? themeSubColor() : 0xFFF59E0B));
      row.addView(ic, new LinearLayout.LayoutParams(AndroidUtilities.dp(22), AndroidUtilities.dp(22)));

      TextView tv = new TextView(ctx);
      tv.setText(DrgLang.get(DEAD_MAN_KEYS[idx]));
      tv.setTextColor(idx == 0 && getDeadManRemainingSec(0) > 0L ? 0xFF2ECC71 : themeTextColor());
      tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
      LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
      tlp.leftMargin = AndroidUtilities.dp(14);
      row.addView(tv, tlp);

      ImageView chk = new ImageView(ctx);
      chk.setImageDrawable(DrgIcons.makeSvg(DrgIcons.CHECK, idx == 0 ? 0xFF2ECC71 : 0xFFF59E0B));
      chks[idx] = chk;
      row.addView(chk, new LinearLayout.LayoutParams(AndroidUtilities.dp(20), AndroidUtilities.dp(20)));

      row.setOnClickListener(v -> {
        v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
        promptArmDeadMan(ctx, DEAD_MAN_SECS[idx], refresh);
      });
      root.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    refresh.run();
    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("pl_dead_man"));
    b.setView(sv);
    b.setNegativeButton(DrgPluginManager.tgStr("Close", "Закрити", "Закрыть", "Close"), null);
    final AlertDialog dlg = b.create();
    dlg.show();

    final Runnable tick = new Runnable() {
      @Override public void run() {
        try {
          if (!dlg.isShowing()) return;
          refresh.run();
          DrgPluginManager.H.postDelayed(this, 1000L);
        } catch (Throwable ignored) {}
      }
    };
    DrgPluginManager.H.postDelayed(tick, 1000L);
  }

  private static void openRecipientPicker(final Context ctx, final int a, final boolean isDeadMan, final Runnable onChanged) {
    try {
      final List<Long> ids = new ArrayList<>();
      final List<String> names = new ArrayList<>();
      SharedPreferences s = isDeadMan ? gsp() : DrgPluginManager.sp(a);
      String didKey = isDeadMan ? "dms_g_notify_did" : "sd_notify_did";
      String nameKey = isDeadMan ? "dms_g_notify_name" : "sd_notify_name";
      String warnKey = isDeadMan ? "dms_g_warn_sent" : "sd_warn_sent";
      long curDid = s != null ? s.getLong(didKey, 0L) : 0L;
      if (curDid != 0L) {
        ids.add(0L);
        names.add(DrgLang.get("dms_clear_recipient"));
      }
      ArrayList<TLRPC.Dialog> dialogs = MessagesController.getInstance(a).getAllDialogs();
      if (dialogs != null) {
        for (int i = 0; i < dialogs.size() && ids.size() < 40; i++) {
          TLRPC.Dialog d = dialogs.get(i);
          if (d == null || d.id == 0L || d.id == 777000L) continue;
          if (d.id > 0L) {
            TLRPC.User u = MessagesController.getInstance(a).getUser(d.id);
            if (u == null || u.self) continue;
            String n = ((u.first_name != null ? u.first_name : "") + " " + (u.last_name != null ? u.last_name : "")).trim();
            if (u.username != null && !u.username.isEmpty()) n += " (@" + u.username + ")";
            if (n.isEmpty()) n = "ID " + d.id;
            ids.add(d.id);
            names.add(n);
          } else {
            TLRPC.Chat ch = MessagesController.getInstance(a).getChat(Math.abs(d.id));
            if (ch == null) continue;
            ids.add(d.id);
            names.add(ch.title != null ? ch.title : ("ID " + d.id));
          }
        }
      }
      if (ids.isEmpty()) {
        DrgPluginManager.toast(DrgLang.get("radar_empty"));
        return;
      }
      AlertDialog.Builder b = new AlertDialog.Builder(ctx);
      b.setTitle(DrgLang.get("dms_recipient_lbl"));
      b.setItems(names.toArray(new CharSequence[0]), (dlg, w) -> {
        long picked = ids.get(w);
        SharedPreferences sp = isDeadMan ? gsp() : DrgPluginManager.sp(a);
        if (sp != null) {
          if (picked == 0L) {
            SharedPreferences.Editor ed = sp.edit().remove(didKey).remove(nameKey);
            if (isDeadMan) ed.remove("dms_g_notify_acc");
            ed.apply();
          } else {
            SharedPreferences.Editor ed = sp.edit()
                .putLong(didKey, picked)
                .putString(nameKey, names.get(w))
                .putBoolean(warnKey, false);
            if (isDeadMan) ed.putInt("dms_g_notify_acc", a);
            ed.apply();
          }
        }
        rescheduleAllAlarms(ctx);
        if (onChanged != null) onChanged.run();
      });
      b.setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null);
      b.show();
    } catch (Throwable ignored) {}
  }

  private static void openPreWarnMessageDialog(final Context ctx, final int a, final boolean isDeadMan, final Runnable onChanged) {
    final String msgKey = isDeadMan ? "dms_g_notify_msg" : "sd_notify_msg";
    final String warnKey = isDeadMan ? "dms_g_warn_sent" : "sd_warn_sent";
    LinearLayout root = new LinearLayout(ctx);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(10), AndroidUtilities.dp(20), AndroidUtilities.dp(4));
    final EditText et = new EditText(ctx);
    GradientDrawable bg = new GradientDrawable();
    bg.setCornerRadius(AndroidUtilities.dp(12));
    bg.setColor(Theme.isCurrentThemeDark() ? 0xFF141B24 : 0xFFF1F4F8);
    bg.setStroke(AndroidUtilities.dp(1), Theme.isCurrentThemeDark() ? 0x33FFFFFF : 0x22000000);
    et.setBackground(bg);
    et.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));
    et.setTextColor(themeTextColor());
    et.setHintTextColor(themeSubColor());
    et.setHint(DrgLang.get("dms_msg_hint"));
    et.setMinLines(2);
    et.setMaxLines(5);
    SharedPreferences s = isDeadMan ? gsp() : DrgPluginManager.sp(a);
    if (s != null) {
      String cur = s.getString(msgKey, "");
      if (cur != null) {
        et.setText(cur);
        et.setSelection(cur.length());
      }
    }
    root.addView(et, new LinearLayout.LayoutParams(-1, -2));

    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("dms_message_lbl"));
    b.setView(root);
    b.setPositiveButton(DrgPluginManager.tgStr("Save", "Зберегти", "Сохранить", "Save"), (d, w) -> {
      SharedPreferences sp = isDeadMan ? gsp() : DrgPluginManager.sp(a);
      if (sp != null) {
        String val = et.getText() != null ? et.getText().toString().trim() : "";
        sp.edit().putString(msgKey, val).putBoolean(warnKey, false).apply();
      }
      rescheduleAllAlarms(ctx);
      if (onChanged != null) onChanged.run();
    });
    b.setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null);
    b.show();
    et.post(() -> AndroidUtilities.showKeyboard(et));
  }

  public static void promptArmDeadMan(final Context rawCtx, final long sec, final Runnable onChanged) {
    final Context ctx = safeCtx(rawCtx);
    if (ctx == null) return;
    if (sec <= 0L) {
      cancelDeadMan(0, true);
      if (onChanged != null) onChanged.run();
      return;
    }
    String msg = DrgLang.get("dms_warn_msg")
        .replace("{time_gen}", formatDurationGen(sec))
        .replace("{time_acc}", formatDurationAcc(sec))
        .replace("{time}", formatDurationAcc(sec));
    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("dms_warn_title"));
    b.setMessage(msg);
    b.setPositiveButton(DrgLang.get("dms_arm_btn"), (d, w) -> verifyAllAccountsAndArmDeadMan(ctx, sec, onChanged));
    b.setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null);
    AlertDialog dlg = b.create();
    dlg.show();
    try {
      TextView pos = (TextView) dlg.getButton(AlertDialog.BUTTON_POSITIVE);
      if (pos != null) pos.setTextColor(0xFFE74C3C);
    } catch (Throwable ignored) {}
  }

  private static void verifyAllAccountsAndArmDeadMan(final Context ctx, final long sec, final Runnable onChanged) {
    final List<Integer> accs = new ArrayList<>();
    for (int i = 0; i < 100; i++) {
      try {
        if (UserConfig.getInstance(i).isClientActivated()) accs.add(i);
      } catch (Throwable ignored) {}
    }
    if (accs.isEmpty()) return;
    SharedPreferences s = gsp();
    if (s != null) {
      SharedPreferences.Editor ed = s.edit();
      for (int i = 0; i < 100; i++) ed.remove("dms_x_" + i);
      ed.apply();
    }
    checkNextAccount2faForDeadMan(ctx, accs, 0, sec, onChanged);
  }

  private static void checkNextAccount2faForDeadMan(final Context ctx, final List<Integer> accs, final int idx, final long sec, final Runnable onChanged) {
    if (idx >= accs.size()) {
      armGlobalDeadManInternal(sec, onChanged);
      return;
    }
    final int acc = accs.get(idx);
    try {
      if (!DrgPluginManager.isNativeInit(acc)) ConnectionsManager.getInstance(acc);
    } catch (Throwable ignored) {}
    final AlertDialog prog = new AlertDialog(ctx, AlertDialog.ALERT_TYPE_SPINNER);
    prog.setCanCancel(false);
    try { prog.show(); } catch (Throwable ignored) {}
    ConnectionsManager.getInstance(acc).sendRequest(new TL_account.getPassword(), (res, err) -> AndroidUtilities.runOnUIThread(() -> {
      try { prog.dismiss(); } catch (Throwable ignored) {}
      if (err != null || !(res instanceof TL_account.Password)) {
        // Skip unreachable account gracefully and continue
        checkNextAccount2faForDeadMan(ctx, accs, idx + 1, sec, onChanged);
        return;
      }
      final TL_account.Password pw = (TL_account.Password) res;
      if (!pw.has_password) {
        checkNextAccount2faForDeadMan(ctx, accs, idx + 1, sec, onChanged);
      } else {
        prompt2faForAccount(ctx, acc, pw, xBytes -> {
          SharedPreferences s = gsp();
          if (s != null && xBytes != null && xBytes.length > 0) {
            s.edit().putString("dms_x_" + acc, Base64.encodeToString(xBytes, Base64.NO_WRAP)).apply();
          }
          checkNextAccount2faForDeadMan(ctx, accs, idx + 1, sec, onChanged);
        }, accountDisplayName(acc));
      }
    }), ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagWithoutLogin);
  }

  private static void armGlobalDeadManInternal(final long sec, final Runnable onChanged) {
    long now = System.currentTimeMillis();
    long due = now + sec * 1000L;
    SharedPreferences s = gsp();
    if (s != null) {
      s.edit()
          .putLong("dms_g_due_ms", due)
          .putLong("dms_g_dur_sec", sec)
          .putBoolean("dms_g_warn_sent", false)
          .putBoolean("dms_g_5m_notif_sent", false)
          .apply();
    }
    scheduleDeadManCheck(0);
    rescheduleAllAlarms(ApplicationLoader.applicationContext);
    DrgPluginManager.notify(DrgLang.get("pl_dead_man"),
        DrgLang.get("dms_armed_toast") + " (" + formatDurationLabel(sec) + ")");
    if (onChanged != null) AndroidUtilities.runOnUIThread(onChanged);
  }

  // ==================== SHARED 2FA VERIFICATION ====================

  private interface On2faOk {
    void onVerified(byte[] xBytes);
  }

  private static void prompt2faForAccount(final Context ctx, final int a, final TL_account.Password pw, final On2faOk onOk, final String accountLabel) {
    LinearLayout root = new LinearLayout(ctx);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(4));

    if (accountLabel != null && !accountLabel.isEmpty()) {
      TextView at = new TextView(ctx);
      at.setText(accountLabel);
      at.setTextColor(0xFF38BDF8);
      at.setTypeface(AndroidUtilities.bold());
      at.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
      at.setPadding(0, 0, 0, AndroidUtilities.dp(6));
      root.addView(at);
    }
    if (pw.hint != null && !pw.hint.isEmpty()) {
      TextView ht = new TextView(ctx);
      ht.setText(DrgLang.get("sd_2fa_hint") + ": " + pw.hint);
      ht.setTextColor(themeSubColor());
      ht.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
      ht.setPadding(0, 0, 0, AndroidUtilities.dp(10));
      root.addView(ht);
    }
    final EditText[] etRef = new EditText[1];
    root.addView(buildPasswordBox(ctx, DrgLang.get("lock_enter"), etRef));

    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("sd_2fa_title"));
    b.setView(root);
    b.setPositiveButton(DrgLang.get("dms_arm_btn"), null);
    b.setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null);
    final AlertDialog dlg = b.create();
    dlg.setOnShowListener(di -> {
      try {
        TextView pos = (TextView) dlg.getButton(AlertDialog.BUTTON_POSITIVE);
        if (pos != null) {
          pos.setTextColor(0xFFE74C3C);
          pos.setOnClickListener(v -> {
            String raw = etRef[0].getText() != null ? etRef[0].getText().toString() : "";
            if (raw.isEmpty()) {
              DrgPluginManager.toast(DrgLang.get("lock_empty"));
              return;
            }
            verify2faHash(ctx, a, pw, raw.getBytes(StandardCharsets.UTF_8), dlg, onOk);
          });
        }
      } catch (Throwable ignored) {}
    });
    dlg.show();
    etRef[0].post(() -> AndroidUtilities.showKeyboard(etRef[0]));
  }

  private static void verify2faHash(final Context ctx, final int a, final TL_account.Password pw, final byte[] pwBytes, final AlertDialog hostDlg, final On2faOk onOk) {
    Utilities.globalQueue.postRunnable(() -> {
      if (!(pw.current_algo instanceof TLRPC.TL_passwordKdfAlgoSHA256SHA256PBKDF2HMACSHA512iter100000SHA256ModPow)) {
        AndroidUtilities.runOnUIThread(() -> DrgPluginManager.toast("Unsupported 2FA algo"));
        return;
      }
      TLRPC.TL_passwordKdfAlgoSHA256SHA256PBKDF2HMACSHA512iter100000SHA256ModPow algo =
          (TLRPC.TL_passwordKdfAlgoSHA256SHA256PBKDF2HMACSHA512iter100000SHA256ModPow) pw.current_algo;
      final byte[] xBytes = SRPHelper.getX(pwBytes, algo);
      TL_account.getPasswordSettings checkReq = new TL_account.getPasswordSettings();
      checkReq.password = SRPHelper.startCheck(xBytes, pw.srp_id, pw.srp_B, algo);
      if (checkReq.password == null) {
        AndroidUtilities.runOnUIThread(() -> DrgPluginManager.toast(DrgLang.get("sd_2fa_wrong")));
        return;
      }
      ConnectionsManager.getInstance(a).sendRequest(checkReq, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
        if (err == null) {
          try { hostDlg.dismiss(); } catch (Throwable ignored) {}
          if (onOk != null) onOk.onVerified(xBytes);
        } else if ("SRP_ID_INVALID".equals(err.text)) {
          ConnectionsManager.getInstance(a).sendRequest(new TL_account.getPassword(), (r2, e2) -> AndroidUtilities.runOnUIThread(() -> {
            if (r2 instanceof TL_account.Password) {
              verify2faHash(ctx, a, (TL_account.Password) r2, pwBytes, hostDlg, onOk);
            }
          }), ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagWithoutLogin);
        } else {
          DrgPluginManager.toast(DrgLang.get("sd_2fa_wrong"));
        }
      }), ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagWithoutLogin);
    });
  }

  // ==================== CHAT PASSWORD LOCK & FOLDABLE GUARD ====================

  private static String sha256Lock(int a, long did, String pw) {
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      byte[] d = md.digest(("drg_lock:" + a + ":" + did + ":" + pw).getBytes(StandardCharsets.UTF_8));
      StringBuilder sb = new StringBuilder(d.length * 2);
      for (byte b : d) sb.append(String.format(Locale.US, "%02x", b & 0xff));
      return sb.toString();
    } catch (Throwable t) {
      return String.valueOf(("drg_lock:" + a + ":" + did + ":" + pw).hashCode());
    }
  }

  private static String lockKey(int a, long did) { return a + "_" + did; }

  public static boolean isChatLocked(int a, long did) {
    if (did == 0L || a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return false;
    return !DrgPluginManager.sp(a).getString("chat_lock_hash_" + did, "").isEmpty();
  }

  public static boolean isChatUnlocked(int a, long did) {
    return did != 0L && unlockedChats.contains(lockKey(a, did));
  }

  public static boolean needsUnlock(int a, long did) {
    return isChatLocked(a, did) && !isChatUnlocked(a, did);
  }

  public static void markUnlocked(int a, long did) {
    if (did == 0L) return;
    synchronized (unlockedChats) {
      unlockedChats.clear();
      unlockedChats.add(lockKey(a, did));
    }
  }

  public static void clearUnlockedChats() {
    synchronized (unlockedChats) {
      unlockedChats.clear();
    }
  }

  public static void keepOnlyUnlocked(int a, long keepDid) {
    String keep = keepDid != 0L ? lockKey(a, keepDid) : null;
    synchronized (unlockedChats) {
      Iterator<String> it = unlockedChats.iterator();
      while (it.hasNext()) {
        String k = it.next();
        if (keep == null || !k.equals(keep)) it.remove();
      }
    }
  }

  public static void lockChatSession(int a, long did) {
    if (did != 0L) unlockedChats.remove(lockKey(a, did));
  }

  public static void onChatResume(int a, long did) {
    if (did != 0L) keepOnlyUnlocked(a, did);
  }

  public static void onDialogsResume() {
    clearUnlockedChats();
  }

  public static void onAppPause(LaunchActivity la) {
    clearUnlockedChats();
    scrubLockedRightPane(la);
  }

  public static boolean verifyChatPassword(int a, long did, String pw) {
    if (pw == null || pw.isEmpty() || did == 0L) return false;
    String saved = DrgPluginManager.sp(a).getString("chat_lock_hash_" + did, "");
    return !saved.isEmpty() && saved.equals(sha256Lock(a, did, pw));
  }

  public static void setChatPassword(int a, long did, String pw) {
    if (did == 0L || a < 0 || a >= 100 || pw == null || pw.isEmpty()) return;
    DrgPluginManager.sp(a).edit().putString("chat_lock_hash_" + did, sha256Lock(a, did, pw)).apply();
    lockChatSession(a, did);
    scrubLockedRightPane(null);
  }

  public static void removeChatPassword(int a, long did) {
    if (did == 0L || a < 0 || a >= 100) return;
    DrgPluginManager.sp(a).edit().remove("chat_lock_hash_" + did).apply();
    unlockedChats.remove(lockKey(a, did));
  }

  public static long extractDialogId(BaseFragment fragment) {
    if (fragment == null) return 0L;
    long did = 0L;
    if (fragment instanceof ChatActivity) {
      did = ((ChatActivity) fragment).getDialogId();
    } else if (fragment instanceof TopicsFragment) {
      did = ((TopicsFragment) fragment).getDialogId();
    }
    if (did != 0L) return did;
    Bundle args = fragment.getArguments();
    if (args != null) {
      long uid = args.getLong("user_id", 0L);
      if (uid != 0L) return uid;
      long cid = args.getLong("chat_id", 0L);
      if (cid != 0L) return -Math.abs(cid);
      int enc = args.getInt("enc_id", 0);
      if (enc != 0) return DialogObject.makeEncryptedDialogId(enc);
      long d2 = args.getLong("dialog_id", 0L);
      if (d2 != 0L) return d2;
    }
    return 0L;
  }

  public static void scrubLockedRightPane(LaunchActivity la) {
    try {
      if (la == null) la = LaunchActivity.instance;
      if (la == null || la.rightActionBarLayout == null) return;
      List<BaseFragment> stack = la.rightActionBarLayout.getFragmentStack();
      if (stack == null || stack.isEmpty()) return;
      boolean hasLocked = false;
      for (int i = 0; i < stack.size(); i++) {
        BaseFragment f = stack.get(i);
        long did = extractDialogId(f);
        if (did != 0L && needsUnlock(f.getCurrentAccount(), did)) {
          hasLocked = true;
          break;
        }
      }
      if (!hasLocked) return;
      la.rightActionBarLayout.removeAllFragments();
      if (la.rightActionBarLayout.getView() != null) {
        la.rightActionBarLayout.getView().setVisibility(View.GONE);
      }
      try {
        Field tf = LaunchActivity.class.getDeclaredField("tabletFullSize");
        tf.setAccessible(true);
        boolean full = tf.getBoolean(la);
        if (!full) {
          Field bf = LaunchActivity.class.getDeclaredField("backgroundTablet");
          bf.setAccessible(true);
          Object bg = bf.get(la);
          if (bg instanceof View) ((View) bg).setVisibility(View.VISIBLE);
        }
      } catch (Throwable ignored) {}
    } catch (Throwable ignored) {}
  }

  public static boolean interceptPresentFragment(final INavigationLayout layout, final INavigationLayout.NavigationParams params) {
    try {
      if (layout == null || params == null || params.fragment == null) return false;
      long did = extractDialogId(params.fragment);
      if (did == 0L) return false;
      int a = params.fragment.getCurrentAccount();
      if (a < 0 || a >= 100) a = UserConfig.selectedAccount;
      keepOnlyUnlocked(a, did);
      if (!needsUnlock(a, did)) return false;
      clearUnlockedChats();
      scrubLockedRightPane(null);
      Context ctx = safeCtx(layout.getParentActivity());
      if (ctx == null) return true;
      promptUnlockChat(ctx, a, did, () -> layout.presentFragment(params));
      return true;
    } catch (Throwable ignored) {
      return false;
    }
  }

  public static void promptUnlockChat(final Context rawCtx, final int a, final long did, final Runnable onUnlocked) {
    final Context ctx = safeCtx(rawCtx);
    if (ctx == null || did == 0L) return;
    long now = SystemClock.uptimeMillis();
    if (now - lastUnlockPromptMs < 250L) return;
    lastUnlockPromptMs = now;
    clearUnlockedChats();

    LinearLayout root = new LinearLayout(ctx);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(10), AndroidUtilities.dp(20), AndroidUtilities.dp(4));
    final EditText[] etRef = new EditText[1];
    root.addView(buildPasswordBox(ctx, DrgLang.get("lock_enter"), etRef));

    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("lock_manage"));
    b.setView(root);
    b.setPositiveButton(DrgLang.get("lock_unlock_btn"), null);
    b.setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null);
    final AlertDialog dlg = b.create();
    dlg.setOnShowListener(di -> {
      try {
        TextView pos = (TextView) dlg.getButton(AlertDialog.BUTTON_POSITIVE);
        if (pos != null) {
          pos.setOnClickListener(v -> {
            String raw = etRef[0].getText() != null ? etRef[0].getText().toString() : "";
            if (verifyChatPassword(a, did, raw)) {
              AndroidUtilities.hideKeyboard(etRef[0]);
              try { dlg.dismiss(); } catch (Throwable ignored) {}
              markUnlocked(a, did);
              if (onUnlocked != null) onUnlocked.run();
            } else {
              try { etRef[0].performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); } catch (Throwable ignored) {}
              etRef[0].setText("");
              DrgPluginManager.toast(DrgLang.get("lock_wrong"));
            }
          });
        }
      } catch (Throwable ignored) {}
    });
    dlg.show();
    etRef[0].post(() -> AndroidUtilities.showKeyboard(etRef[0]));
  }

  public static void openChatLockMenu(final Context rawCtx, final int a, final long did) {
    final Context ctx = safeCtx(rawCtx);
    if (ctx == null || did == 0L) return;
    if (!isChatLocked(a, did)) {
      promptSetPassword(ctx, a, did);
    } else {
      promptUnlockChat(ctx, a, did, () -> showManageLockedDialog(ctx, a, did));
    }
  }

  private static void showManageLockedDialog(final Context ctx, final int a, final long did) {
    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("lock_manage"));
    CharSequence[] items = new CharSequence[]{
        DrgLang.get("lock_change"),
        DrgLang.get("lock_remove")
    };
    b.setItems(items, (d, which) -> {
      if (which == 0) {
        promptSetPassword(ctx, a, did);
      } else if (which == 1) {
        removeChatPassword(a, did);
        DrgPluginManager.toast(DrgLang.get("lock_removed"));
      }
    });
    b.setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null);
    b.show();
  }

  public static void promptSetPassword(final Context rawCtx, final int a, final long did) {
    final Context ctx = safeCtx(rawCtx);
    if (ctx == null || did == 0L) return;

    LinearLayout root = new LinearLayout(ctx);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(10), AndroidUtilities.dp(20), AndroidUtilities.dp(4));

    final EditText[] et1 = new EditText[1];
    final EditText[] et2 = new EditText[1];
    root.addView(buildPasswordBox(ctx, DrgLang.get("lock_enter"), et1));
    View sp = new View(ctx);
    root.addView(sp, new LinearLayout.LayoutParams(1, AndroidUtilities.dp(10)));
    root.addView(buildPasswordBox(ctx, DrgLang.get("lock_confirm"), et2));

    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("lock_set"));
    b.setView(root);
    b.setPositiveButton(DrgPluginManager.tgStr("Save", "Зберегти", "Сохранить", "Save"), null);
    b.setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null);
    final AlertDialog dlg = b.create();
    dlg.setOnShowListener(di -> {
      try {
        TextView pos = (TextView) dlg.getButton(AlertDialog.BUTTON_POSITIVE);
        if (pos != null) {
          pos.setOnClickListener(v -> {
            String p1 = et1[0].getText() != null ? et1[0].getText().toString() : "";
            String p2 = et2[0].getText() != null ? et2[0].getText().toString() : "";
            if (p1.isEmpty()) {
              DrgPluginManager.toast(DrgLang.get("lock_empty"));
              return;
            }
            if (!p1.equals(p2)) {
              DrgPluginManager.toast(DrgLang.get("lock_mismatch"));
              return;
            }
            AndroidUtilities.hideKeyboard(et2[0]);
            try { dlg.dismiss(); } catch (Throwable ignored) {}
            setChatPassword(a, did, p1);
            DrgPluginManager.toast(DrgLang.get("lock_saved"));
          });
        }
      } catch (Throwable ignored) {}
    });
    dlg.show();
    et1[0].post(() -> AndroidUtilities.showKeyboard(et1[0]));
  }
}
