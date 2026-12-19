package com.omega.nexora;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

public class SmsReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(final Context context, Intent intent) {
        if (context == null || intent == null) return;
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) return;
        if (!Brand.valid(context)) return;
        if (!Projects.hasAny(context)) return;
        SmsMessage[] msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (msgs == null || msgs.length == 0) return;
        final String address = msgs[0].getOriginatingAddress();
        if (address == null) return;
        StringBuilder sb = new StringBuilder();
        for (SmsMessage m : msgs) { String b = m.getMessageBody(); if (b != null) sb.append(b); }
        final String body = sb.toString();
        final int slot = SimSlot.fromIntent(context, intent);
        final Context app = context.getApplicationContext();

        final PendingResult pending = goAsync();
        try {
            new Thread(() -> {
                try {
                    Sync.handle(app, address, body, slot);
                    SmsInbox.scan(app);
                } catch (Exception ignored) {
                } finally {
                    pending.finish();
                }
            }, "nexora-sms-receive").start();
        } catch (Throwable ignored) {
            pending.finish();
        }
    }
}
