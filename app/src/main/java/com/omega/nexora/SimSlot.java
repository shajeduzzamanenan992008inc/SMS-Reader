package com.omega.nexora;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;

import androidx.core.content.ContextCompat;

/** Works out which SIM (1 / 2) an SMS came in on. 0 = unknown (never a reason to drop an SMS). */
public final class SimSlot {
    private SimSlot() {}

    public static int fromSubId(Context c, int subId) {
        if (subId < 0) return 0;
        try {
            if (Build.VERSION.SDK_INT >= 22
                    && ContextCompat.checkSelfPermission(c, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                SubscriptionManager sm = (SubscriptionManager) c.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
                SubscriptionInfo si = sm.getActiveSubscriptionInfo(subId);
                if (si != null) return si.getSimSlotIndex() + 1;
            }
        } catch (Exception ignored) { }
        return 0;
    }

    public static int fromIntent(Context c, Intent i) {
        int sub = i.getIntExtra("subscription", i.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX",
                i.getIntExtra("sub_id", i.getIntExtra("subscription_id", -1))));
        int s = fromSubId(c, sub);
        if (s != 0) return s;
        String[] keys = {"slot", "android.telephony.extra.SLOT_INDEX", "simSlot", "slot_id", "simId", "phone", "slotId"};
        for (String k : keys) {
            int v = i.getIntExtra(k, -1);
            if (v == 0 || v == 1) return v + 1;
        }
        return 0;
    }
}
