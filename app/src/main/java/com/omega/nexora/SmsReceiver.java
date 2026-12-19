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
        final IncomingSms sms = fromIntent(context, intent);
        if (sms == null) return;
        final Context app = context.getApplicationContext();

        final PendingResult pending = goAsync();
        try {
            new Thread(() -> {
                try {
                    Sync.handle(app, sms.address, sms.body, sms.receivedAt, sms.slot);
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

    static IncomingSms fromIntent(Context context, Intent intent) {
        if (context == null || intent == null
                || !Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) return null;
        SmsMessage[] messages = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (messages == null || messages.length == 0) return null;
        String address = messages[0].getOriginatingAddress();
        if (address == null) return null;
        String body = bodyFromMessages(messages, address);
        if (body == null) return null;
        long receivedAt = receivedAt(messages, System.currentTimeMillis());
        int resolvedSlot = SimSlot.fromIntent(context, intent);
        Integer slot = resolvedSlot > 0 ? resolvedSlot : null;
        return new IncomingSms(address, body, receivedAt, slot);
    }

    static final class IncomingSms {
        final String address;
        final String body;
        final long receivedAt;
        final Integer slot;

        IncomingSms(String address, String body, long receivedAt, Integer slot) {
            this.address = address;
            this.body = body;
            this.receivedAt = receivedAt;
            this.slot = slot;
        }
    }

    static String bodyFromMessages(SmsMessage[] messages, String address) {
        if (messages == null || messages.length == 0 || address == null) return null;
        StringBuilder body = new StringBuilder();
        for (SmsMessage message : messages) {
            if (message == null || !address.equals(message.getOriginatingAddress())) return null;
            String part = message.getMessageBody();
            if (part != null) body.append(part);
        }
        return body.length() > 0 ? body.toString() : null;
    }

    static long receivedAt(SmsMessage[] messages, long fallback) {
        if (messages == null || messages.length == 0 || messages[0] == null) return fallback;
        long timestamp = messages[0].getTimestampMillis();
        return timestamp > 0L ? timestamp : fallback;
    }
}
