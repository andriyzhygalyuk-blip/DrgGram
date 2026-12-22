package org.telegram.messenger;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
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
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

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

  private static final Object[] SD_TOKENS = new Object[100];
  private static final AtomicBoolean[] SD_EXECUTING = new AtomicBoolean[100];
  private static final Object[] DMS_TOKENS = new Object[100];
  private static final AtomicBoolean[] DMS_EXECUTING = new AtomicBoolean[100];
  private static final long[] DMS_LAST_TOUCH_MS = new long[100];
  static {
    for (int i = 0; i < 100; i++) {
      SD_TOKENS[i] = new Object();
      SD_EXECUTING[i] = new AtomicBoolean(false);
      DMS_TOKENS[i] = new Object();
      DMS_EXECUTING[i] = new AtomicBoolean(false);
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

  private static Context safeCtx(Context ctx) {
    if (ctx instanceof Activity && !((Activity) ctx).isFinishing()) return ctx;
    if (LaunchActivity.instance != null && !LaunchActivity.instance.isFinishing()) return LaunchActivity.instance;
    return ctx != null ? ctx : ApplicationLoader.applicationContext;
  }

  private static int themeBgColor() {
    try { return Theme.isCurrentThemeDark() ? 0xFF1F2733 : 0xFFFFFFFF; }
    catch (Throwable ignored) { return 0xFF1F2733; }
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

  // ==================== SHARED ALARM SCHEDULER ====================

  public static void rescheduleAllAlarms(Context rawCtx) {
    try {
      Context ctx = rawCtx != null ? rawCtx.getApplicationContext() : ApplicationLoader.applicationContext;
      if (ctx == null) return;
      long now = System.currentTimeMillis();
      long earliest = 0L;
      for (int i = 0; i < 100; i++) {
        long sd = getSelfDestructDueMs(i);
        if (sd > 0L && (earliest == 0L || sd < earliest)) earliest = sd;
        long dm = getDeadManDueMs(i);
        if (dm > 0L && (earliest == 0L || dm < earliest)) earliest = dm;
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

  // ==================== SHARED ACCOUNT DELETION ENGINE ====================

  private static void executeAccountDeletion(
      final int a,
      final boolean isDeadMan,
      final String reason,
      final String xPrefKey,
      final String titleKey,
      final String deletedKey,
      final Runnable onDoneClear
  ) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return;
    final long due = isDeadMan ? getDeadManDueMs(a) : getSelfDestructDueMs(a);
    if (due <= 0L || System.currentTimeMillis() < due) return;
    final Object tok = isDeadMan ? DMS_TOKENS[a] : SD_TOKENS[a];
    final AtomicBoolean exec = isDeadMan ? DMS_EXECUTING[a] : SD_EXECUTING[a];
    if (!DrgPluginManager.isNativeInit(a) || !UserConfig.getInstance(a).isClientActivated()) {
      DrgPluginManager.H.postAtTime(() -> executeAccountDeletion(a, isDeadMan, reason, xPrefKey, titleKey, deletedKey, onDoneClear), tok, SystemClock.uptimeMillis() + 2500L);
      return;
    }
    if (!exec.compareAndSet(false, true)) return;

    TL_account.getPassword pwReq = new TL_account.getPassword();
    ConnectionsManager.getInstance(a).sendRequest(pwReq, (pwRes, pwErr) -> {
      if (pwErr != null || !(pwRes instanceof TL_account.Password)) {
        exec.set(false);
        DrgPluginManager.H.postAtTime(() -> executeAccountDeletion(a, isDeadMan, reason, xPrefKey, titleKey, deletedKey, onDoneClear), tok, SystemClock.uptimeMillis() + 10000L);
        return;
      }
      final TL_account.Password pw = (TL_account.Password) pwRes;
      Utilities.globalQueue.postRunnable(() -> {
        try {
          long curDue = isDeadMan ? getDeadManDueMs(a) : getSelfDestructDueMs(a);
          if (curDue <= 0L) {
            exec.set(false);
            return;
          }
          final TL_account_deleteAccountV2 req = new TL_account_deleteAccountV2();
          req.reason = reason;
          if (pw.has_password) {
            String savedB64 = DrgPluginManager.sp(a).getString(xPrefKey, "");
            if (savedB64 == null || savedB64.isEmpty()
                || !(pw.current_algo instanceof TLRPC.TL_passwordKdfAlgoSHA256SHA256PBKDF2HMACSHA512iter100000SHA256ModPow)) {
              exec.set(false);
              onDoneClear.run();
              DrgPluginManager.notify(DrgLang.get(titleKey), DrgLang.get("sd_2fa_wrong"));
              return;
            }
            byte[] xBytes = Base64.decode(savedB64, Base64.DEFAULT);
            TLRPC.TL_passwordKdfAlgoSHA256SHA256PBKDF2HMACSHA512iter100000SHA256ModPow algo =
                (TLRPC.TL_passwordKdfAlgoSHA256SHA256PBKDF2HMACSHA512iter100000SHA256ModPow) pw.current_algo;
            req.password = SRPHelper.startCheck(xBytes, pw.srp_id, pw.srp_B, algo);
            if (req.password == null) {
              exec.set(false);
              onDoneClear.run();
              DrgPluginManager.notify(DrgLang.get(titleKey), DrgLang.get("sd_2fa_wrong"));
              return;
            }
          }
          ConnectionsManager.getInstance(a).sendRequest(req, (delRes, delErr) -> AndroidUtilities.runOnUIThread(() -> {
            if (delRes instanceof TLRPC.TL_boolTrue) {
              onDoneClear.run();
              DrgPluginManager.notify(DrgLang.get(titleKey), DrgLang.get(deletedKey));
              try { MessagesController.getInstance(a).performLogout(0); } catch (Throwable ignored) {}
            } else if (delErr != null && "INPUT_METHOD_INVALID".equals(delErr.text) && !pw.has_password) {
              TL_account.deleteAccount legacy = new TL_account.deleteAccount();
              legacy.reason = reason;
              ConnectionsManager.getInstance(a).sendRequest(legacy, (r2, e2) -> AndroidUtilities.runOnUIThread(() -> {
                if (r2 instanceof TLRPC.TL_boolTrue) {
                  onDoneClear.run();
                  DrgPluginManager.notify(DrgLang.get(titleKey), DrgLang.get(deletedKey));
                  try { MessagesController.getInstance(a).performLogout(0); } catch (Throwable ignored) {}
                } else {
                  exec.set(false);
                  if (e2 != null) {
                    onDoneClear.run();
                    DrgPluginManager.notify(DrgLang.get(titleKey), e2.text);
                  }
                }
              }), ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagWithoutLogin);
            } else if (delErr != null && "SRP_ID_INVALID".equals(delErr.text)) {
              exec.set(false);
              DrgPluginManager.H.postAtTime(() -> executeAccountDeletion(a, isDeadMan, reason, xPrefKey, titleKey, deletedKey, onDoneClear), tok, SystemClock.uptimeMillis() + 500L);
            } else {
              exec.set(false);
              String msg = delErr != null && delErr.text != null ? delErr.text : "Error";
              onDoneClear.run();
              DrgPluginManager.notify(DrgLang.get(titleKey), msg);
            }
          }), ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagWithoutLogin);
        } catch (Throwable t) {
          exec.set(false);
          DrgPluginManager.notify(DrgLang.get(titleKey), String.valueOf(t.getMessage()));
        }
      });
    }, ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagWithoutLogin);
  }

  // ==================== ACCOUNT SELF-DESTRUCT ====================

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
    if (rem <= 0L) return 0L;
    return (rem + 999L) / 1000L;
  }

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

  public static String formatDurationLabel(long sec) {
    for (int i = 1; i < SELF_DESTRUCT_SECS.length; i++) {
      if (SELF_DESTRUCT_SECS[i] == sec) return DrgLang.get(SELF_DESTRUCT_KEYS[i]);
    }
    for (int i = 1; i < DEAD_MAN_SECS.length; i++) {
      if (DEAD_MAN_SECS[i] == sec) return DrgLang.get(DEAD_MAN_KEYS[i]);
    }
    return formatRemaining(sec);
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
        .putLong("self_destruct_dur_sec", sec);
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
      executeSelfDestructNow(a);
      return;
    }
    final Object tok = SD_TOKENS[a];
    DrgPluginManager.H.removeCallbacksAndMessages(tok);
    long wait = Math.min(rem + 80L, 15000L);
    DrgPluginManager.H.postAtTime(() -> scheduleSelfDestructCheck(a), tok, SystemClock.uptimeMillis() + wait);
  }

  public static void executeSelfDestructNow(final int a) {
    executeAccountDeletion(a, false, "User self-destruct timer", "self_destruct_x",
        "pl_self_destruct", "sd_deleted_toast", () -> cancelSelfDestruct(a, false));
  }

  public static void openSelfDestructSheet(final Context rawCtx, final int a) {
    final Context ctx = safeCtx(rawCtx);
    if (ctx == null) return;
    LinearLayout root = new LinearLayout(ctx);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(8), AndroidUtilities.dp(18), AndroidUtilities.dp(6));

    final TextView statusTv = new TextView(ctx);
    statusTv.setTextColor(0xFFE74C3C);
    statusTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
    statusTv.setTypeface(AndroidUtilities.bold());
    statusTv.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(2), AndroidUtilities.dp(6), AndroidUtilities.dp(10));
    root.addView(statusTv);

    final ImageView[] chks = new ImageView[SELF_DESTRUCT_SECS.length];
    final Runnable refresh = () -> {
      long rem = getSelfDestructRemainingSec(a);
      long act = rem > 0L ? getSelfDestructDurationSec(a) : 0L;
      if (rem > 0L) {
        statusTv.setText(DrgLang.get("sd_remaining") + " " + formatRemaining(rem));
        statusTv.setVisibility(View.VISIBLE);
      } else {
        statusTv.setVisibility(View.GONE);
      }
      for (int i = 0; i < SELF_DESTRUCT_SECS.length; i++) {
        if (chks[i] != null) chks[i].setVisibility(SELF_DESTRUCT_SECS[i] == act ? View.VISIBLE : View.GONE);
      }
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
    b.setView(root);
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
    String durLbl = formatDurationLabel(sec);
    String msg = DrgLang.get("sd_confirm_msg").replace("{time}", durLbl);
    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("sd_confirm_title"));
    b.setMessage(msg);
    b.setPositiveButton(DrgLang.get("sd_arm_btn"), (d, w) -> verifyAndArm(ctx, a, sec, false, onChanged));
    b.setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null);
    AlertDialog dlg = b.create();
    dlg.show();
    try {
      TextView pos = (TextView) dlg.getButton(AlertDialog.BUTTON_POSITIVE);
      if (pos != null) pos.setTextColor(0xFFE74C3C);
    } catch (Throwable ignored) {}
  }

  // ==================== DEAD MAN'S SWITCH (INACTIVITY AUTO-DELETE) ====================

  public static long getDeadManDueMs(int a) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return 0L;
    return DrgPluginManager.sp(a).getLong("dms_due_ms", 0L);
  }

  public static long getDeadManDurationSec(int a) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return 0L;
    return DrgPluginManager.sp(a).getLong("dms_dur_sec", 0L);
  }

  public static long getDeadManRemainingSec(int a) {
    long due = getDeadManDueMs(a);
    if (due <= 0L) return 0L;
    long rem = due - System.currentTimeMillis();
    if (rem <= 0L) return 0L;
    return (rem + 999L) / 1000L;
  }

  public static void cancelDeadMan(final int a, final boolean showToast) {
    if (a < 0 || a >= 100) return;
    DrgPluginManager.H.removeCallbacksAndMessages(DMS_TOKENS[a]);
    DMS_EXECUTING[a].set(false);
    DMS_LAST_TOUCH_MS[a] = 0L;
    try {
      if (ApplicationLoader.applicationContext != null) {
        DrgPluginManager.sp(a).edit()
            .remove("dms_due_ms")
            .remove("dms_dur_sec")
            .remove("dms_x")
            .apply();
      }
    } catch (Throwable ignored) {}
    rescheduleAllAlarms(ApplicationLoader.applicationContext);
    if (showToast) {
      DrgPluginManager.toast(DrgLang.get("dms_cancelled_toast"));
    }
  }

  private static void armDeadManInternal(final int a, final long sec, final byte[] xBytes, final Runnable onChanged) {
    long now = System.currentTimeMillis();
    long due = now + sec * 1000L;
    SharedPreferences.Editor ed = DrgPluginManager.sp(a).edit()
        .putLong("dms_due_ms", due)
        .putLong("dms_dur_sec", sec);
    if (xBytes != null && xBytes.length > 0) {
      ed.putString("dms_x", Base64.encodeToString(xBytes, Base64.NO_WRAP));
    } else {
      ed.remove("dms_x");
    }
    ed.apply();
    DMS_LAST_TOUCH_MS[a] = now;
    scheduleDeadManCheck(a);
    rescheduleAllAlarms(ApplicationLoader.applicationContext);
    DrgPluginManager.notify(DrgLang.get("pl_dead_man"),
        DrgLang.get("dms_armed_toast") + " (" + formatDurationLabel(sec) + ")");
    if (onChanged != null) AndroidUtilities.runOnUIThread(onChanged);
  }

  public static void touchDeadMan(final int a) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return;
    try {
      long durSec = getDeadManDurationSec(a);
      if (durSec <= 0L) return;
      long now = System.currentTimeMillis();
      long due = getDeadManDueMs(a);
      if (due > 0L && now >= due) {
        executeDeadManNow(a);
        return;
      }
      if (now - DMS_LAST_TOUCH_MS[a] < 30000L && (due - now) > 600000L) return;
      DMS_LAST_TOUCH_MS[a] = now;
      long newDue = now + durSec * 1000L;
      DrgPluginManager.sp(a).edit().putLong("dms_due_ms", newDue).apply();
      scheduleDeadManCheck(a);
      rescheduleAllAlarms(ApplicationLoader.applicationContext);
    } catch (Throwable ignored) {}
  }

  public static void checkAllDeadMan() {
    for (int i = 0; i < 100; i++) {
      try {
        if (getDeadManDueMs(i) > 0L && UserConfig.getInstance(i).isClientActivated()) {
          scheduleDeadManCheck(i);
        }
      } catch (Throwable ignored) {}
    }
  }

  public static void scheduleDeadManCheck(final int a) {
    if (a < 0 || a >= 100 || ApplicationLoader.applicationContext == null) return;
    long due = getDeadManDueMs(a);
    if (due <= 0L) return;
    long rem = due - System.currentTimeMillis();
    if (rem <= 0L) {
      executeDeadManNow(a);
      return;
    }
    final Object tok = DMS_TOKENS[a];
    DrgPluginManager.H.removeCallbacksAndMessages(tok);
    long wait = Math.min(rem + 80L, 60000L);
    DrgPluginManager.H.postAtTime(() -> scheduleDeadManCheck(a), tok, SystemClock.uptimeMillis() + wait);
  }

  public static void executeDeadManNow(final int a) {
    executeAccountDeletion(a, true, "Dead man's switch inactivity timer", "dms_x",
        "pl_dead_man", "dms_deleted_toast", () -> cancelDeadMan(a, false));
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

    final TextView statusTv = new TextView(ctx);
    statusTv.setTextColor(0xFFF59E0B);
    statusTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
    statusTv.setTypeface(AndroidUtilities.bold());
    statusTv.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(2), AndroidUtilities.dp(6), AndroidUtilities.dp(8));
    root.addView(statusTv);

    final ImageView[] chks = new ImageView[DEAD_MAN_SECS.length];
    final Runnable refresh = () -> {
      long rem = getDeadManRemainingSec(a);
      long act = rem > 0L ? getDeadManDurationSec(a) : 0L;
      if (rem > 0L) {
        statusTv.setText(DrgLang.get("dms_remaining") + " " + formatRemaining(rem));
        statusTv.setVisibility(View.VISIBLE);
      } else {
        statusTv.setVisibility(View.GONE);
      }
      for (int i = 0; i < DEAD_MAN_SECS.length; i++) {
        if (chks[i] != null) chks[i].setVisibility(DEAD_MAN_SECS[i] == act ? View.VISIBLE : View.GONE);
      }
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
      tv.setTextColor(idx == 0 && getDeadManRemainingSec(a) > 0L ? 0xFF2ECC71 : themeTextColor());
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
        promptArmDeadMan(ctx, a, DEAD_MAN_SECS[idx], refresh);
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

  public static void promptArmDeadMan(final Context rawCtx, final int a, final long sec, final Runnable onChanged) {
    final Context ctx = safeCtx(rawCtx);
    if (ctx == null) return;
    if (sec <= 0L) {
      cancelDeadMan(a, true);
      if (onChanged != null) onChanged.run();
      return;
    }
    String durLbl = formatDurationLabel(sec);
    String msg = DrgLang.get("dms_warn_msg").replace("{time}", durLbl);
    AlertDialog.Builder b = new AlertDialog.Builder(ctx);
    b.setTitle(DrgLang.get("dms_warn_title"));
    b.setMessage(msg);
    b.setPositiveButton(DrgLang.get("dms_arm_btn"), (d, w) -> verifyAndArm(ctx, a, sec, true, onChanged));
    b.setNegativeButton(DrgPluginManager.tgStr("Cancel", "Скасувати", "Отмена", "Cancel"), null);
    AlertDialog dlg = b.create();
    dlg.show();
    try {
      TextView pos = (TextView) dlg.getButton(AlertDialog.BUTTON_POSITIVE);
      if (pos != null) pos.setTextColor(0xFFE74C3C);
    } catch (Throwable ignored) {}
  }

  // ==================== SHARED 2FA VERIFICATION ====================

  private static void verifyAndArm(final Context ctx, final int a, final long sec, final boolean isDeadMan, final Runnable onChanged) {
    final AlertDialog prog = new AlertDialog(ctx, AlertDialog.ALERT_TYPE_SPINNER);
    prog.setCanCancel(false);
    try { prog.show(); } catch (Throwable ignored) {}
    TL_account.getPassword req = new TL_account.getPassword();
    ConnectionsManager.getInstance(a).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
      try { prog.dismiss(); } catch (Throwable ignored) {}
      if (err != null || !(res instanceof TL_account.Password)) {
        DrgPluginManager.toast(err != null && err.text != null ? err.text : "Error");
        return;
      }
      final TL_account.Password pw = (TL_account.Password) res;
      if (!pw.has_password) {
        if (isDeadMan) armDeadManInternal(a, sec, null, onChanged);
        else armSelfDestructInternal(a, sec, null, onChanged);
      } else {
        prompt2faAndArm(ctx, a, sec, isDeadMan, pw, onChanged);
      }
    }), ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagWithoutLogin);
  }

  private static void prompt2faAndArm(final Context ctx, final int a, final long sec, final boolean isDeadMan, final TL_account.Password pw, final Runnable onChanged) {
    LinearLayout root = new LinearLayout(ctx);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(4));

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
    b.setPositiveButton(DrgLang.get(isDeadMan ? "dms_arm_btn" : "sd_arm_btn"), null);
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
            verify2faHash(ctx, a, sec, isDeadMan, pw, raw.getBytes(StandardCharsets.UTF_8), dlg, onChanged);
          });
        }
      } catch (Throwable ignored) {}
    });
    dlg.show();
    etRef[0].post(() -> AndroidUtilities.showKeyboard(etRef[0]));
  }

  private static void verify2faHash(final Context ctx, final int a, final long sec, final boolean isDeadMan, final TL_account.Password pw, final byte[] pwBytes, final AlertDialog hostDlg, final Runnable onChanged) {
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
          if (isDeadMan) armDeadManInternal(a, sec, xBytes, onChanged);
          else armSelfDestructInternal(a, sec, xBytes, onChanged);
        } else if ("SRP_ID_INVALID".equals(err.text)) {
          ConnectionsManager.getInstance(a).sendRequest(new TL_account.getPassword(), (r2, e2) -> AndroidUtilities.runOnUIThread(() -> {
            if (r2 instanceof TL_account.Password) {
              verify2faHash(ctx, a, sec, isDeadMan, (TL_account.Password) r2, pwBytes, hostDlg, onChanged);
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
    if (did != 0L) {
      keepOnlyUnlocked(a, did);
    }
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
      // Switching to ANY other chat immediately re-locks the previous one
      keepOnlyUnlocked(a, did);
      if (!needsUnlock(a, did)) {
        return false;
      }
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
