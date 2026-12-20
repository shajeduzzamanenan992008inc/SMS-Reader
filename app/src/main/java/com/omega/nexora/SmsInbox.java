package com.omega.nexora;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;

import androidx.core.content.ContextCompat;

/**
 * Safety net for phones (Infinix / Tecno / Samsung ...) that sometimes never deliver the
 * SMS_RECEIVED broadcast to a background app. Reads the system inbox (bKash / Nagad / Rocket only)
 * and stores whatever the broadcast missed. Needs READ_SMS; silently does nothing without it.
 */
public final class SmsInbox {
    private SmsInbox() {}

    private static final String KEY = "inboxLastDate";

    public static boolean canRead(Context c) {
        return ContextCompat.checkSelfPermission(c, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED;
    }

    /** Returns how many new SMS were found. */
    public static synchronized int scan(Context ctx) {
        if (!canRead(ctx) || !Projects.hasAny(ctx)) return 0;
        long last = Prefs.sp(ctx).getLong(KEY, 0L);
        long now = System.currentTimeMillis();
        if (last == 0L) last = now - 3L * 86400000L;          // first run: look back 3 days
        long newest = last;
        int added = 0;
        Cursor cur = null;
        try {
            String[] cols = {"address", "body", "date", "sub_id"};
            try {
                cur = ctx.getContentResolver().query(Uri.parse("content://sms/inbox"), cols,
                        "date > ?", new String[]{String.valueOf(last - 60000L)}, "date ASC");
            } catch (Exception e) {      // some OEMs have no sub_id column
                cur = ctx.getContentResolver().query(Uri.parse("content://sms/inbox"),
                        new String[]{"address", "body", "date"},
                        "date > ?", new String[]{String.valueOf(last - 60000L)}, "date ASC");
            }
            if (cur == null) return 0;
            int iA = cur.getColumnIndex("address"), iB = cur.getColumnIndex("body"),
                    iD = cur.getColumnIndex("date"), iS = cur.getColumnIndex("sub_id");
            if (iA < 0 || iB < 0 || iD < 0) return 0;
            while (cur.moveToNext()) {
                String address = cur.getString(iA);
                String body = cur.getString(iB);
                long date = cur.getLong(iD);
                if (date > newest) newest = date;
                if (address == null || body == null) continue;
                int slot = 0;
                if (iS >= 0 && !cur.isNull(iS)) slot = SimSlot.fromSubId(ctx, cur.getInt(iS));
                if (Sync.ingest(ctx, address, body, date, slot)) added++;
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        Prefs.sp(ctx).edit().putLong(KEY, newest).apply();
        if (added > 0) {
            SyncScheduler.enqueueImmediate(ctx);
        }
        return added;
    }
}
