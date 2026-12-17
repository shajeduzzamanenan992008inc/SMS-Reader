package com.omega.nexora;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        if (Projects.hasAny(context)) {
            SyncScheduler.ensurePeriodicScheduled(context);
            SyncScheduler.enqueueImmediate(context);
            if (Prefs.keepAlive(context)) KeepAliveService.start(context);
        }
    }
}
