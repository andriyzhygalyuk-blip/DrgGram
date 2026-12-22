package org.telegram.messenger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class DrgSecurityReceiver extends BroadcastReceiver {
  public static final String ACTION_ALARM = "org.telegram.messenger.DRG_SEC_ALARM";

  @Override
  public void onReceive(Context context, Intent intent) {
    if (context == null) return;
    try {
      ApplicationLoader.postInitApplication();
    } catch (Throwable ignored) {}
    try {
      DrgSecurity.checkAllSelfDestruct();
      DrgSecurity.checkAllDeadMan();
      DrgSecurity.rescheduleAllAlarms(context);
    } catch (Throwable ignored) {}
  }
}
