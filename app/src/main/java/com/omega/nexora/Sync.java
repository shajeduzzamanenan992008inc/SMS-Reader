package com.omega.nexora;

import android.content.Context;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Sync {
    private Sync() {}

    /** Called for every incoming SMS (on a background thread). Stores it first, uploads best-effort. */
    public static void handle(Context ctx, String address, String body, int slot) {
        ingest(ctx, address, body, System.currentTimeMillis(), slot);
        if (LOCK.tryLock()) {           // never block the receiver behind a long running sync
            LOCK.unlock();
            try { flush(ctx); } catch (Exception ignored) { }
        }
    }

    /** Stores one SMS (from broadcast or inbox scan). false = ignored or already stored. */
    public static boolean ingest(Context ctx, String address, String body, long time, int slot) {
        String provider = SmsParser.provider(address);
        if (provider == null) return false;   // other senders are never stored
        SmsParser.Payment pay = SmsParser.parse(body);
        Sms sms = new Sms(time + "_" + (int) (Math.random() * 100000),
                address, body, time, provider,
                pay != null ? pay.trx : "", pay != null ? pay.amount : 0.0, pay != null ? pay.from : "", slot);
        if (pay != null) {
            for (Project p : Projects.all(ctx)) if (p.accepts(provider, slot)) sms.targets.put(p.id, 0);
        }
        return Store.add(ctx, sms);
    }

    private static final java.util.concurrent.locks.ReentrantLock LOCK = new java.util.concurrent.locks.ReentrantLock();

    /** Upload to every project, refresh "used" status, block duplicates, send heartbeats. */
    public static SyncResult flush(Context ctx) {
        LOCK.lock();
        try { return flushLocked(ctx); } finally { LOCK.unlock(); }
    }

    private static SyncResult flushLocked(Context ctx) {
        try { SmsInbox.scan(ctx); } catch (Exception ignored) { }
        if (!Brand.valid(ctx)) return new SyncResult(false, "অ্যাপ বৈধ নয় — অফিসিয়াল সংস্করণ ইনস্টল করুন");
        List<Project> projects = new ArrayList<>();
        for (Project p : Projects.all(ctx)) if (p.active) projects.add(p);
        if (projects.isEmpty()) {
            String m = "কোনো সক্রিয় প্রজেক্ট নেই";
            Prefs.setError(ctx, m);
            return new SyncResult(false, m);
        }

        int sent = 0;
        List<String> errors = new ArrayList<>();
        for (final Project p : projects) {
            try {
                sent += syncProject(ctx, p);
                Projects.update(ctx, p.id, new Projects.Mut() {
                    @Override public void apply(Project x) { x.lastOk = System.currentTimeMillis(); x.lastError = ""; }
                });
            } catch (IOException e) {
                final String m = errorText(e);
                Projects.update(ctx, p.id, new Projects.Mut() {
                    @Override public void apply(Project x) { x.lastError = m; }
                });
                errors.add(p.name + ": " + m);
            }
        }
        try { crossBlock(ctx); } catch (IOException ignored) { }

        if (errors.isEmpty()) {
            Prefs.setOk(ctx);
            return new SyncResult(true, "সিঙ্ক সফল • আপলোড " + sent);
        }
        StringBuilder sb = new StringBuilder();
        for (String e : errors) { if (sb.length() > 0) sb.append("\n"); sb.append(e); }
        Prefs.setError(ctx, sb.toString());
        return new SyncResult(false, sb.toString().replace("\n", "; "));
    }

    private static int syncProject(Context ctx, final Project p) throws IOException {
        if (!Api.isReaderActive(p.dbUrl, p.key)) throw new KeyDisabled();

        int sent = 0;
        for (Sms s : Store.all(ctx)) {
            if (!s.isPayment()) continue;
            Integer st = s.targets.get(p.id);
            if (st == null || st != 0) continue;
            JSONObject json = new JSONObject();
            try {
                json.put("method", s.method).put("amount", s.amount).put("sender", s.from)
                        .put("time", fmt(s.time)).put("receivedAt", s.time)
                        .put("used", false).put("trx", s.trx);
            } catch (JSONException ignored) { }
            Api.putIfAbsent(p.dbUrl, "sms_inbox/" + s.trx, json.toString());
            Store.update(ctx, s.id, new Store.Mut() {
                @Override public void apply(Sms x) { x.targets.put(p.id, 1); }
            });
            sent++;
        }

        int checked = 0;
        for (Sms s : Store.all(ctx)) {
            if (checked >= 40) break;
            if (!s.isPayment()) continue;
            Integer st = s.targets.get(p.id);
            if (st == null || st != 1) continue;
            checked++;
            if ("true".equals(Api.get(p.dbUrl, "sms_inbox/" + s.trx + "/used"))) {
                Store.update(ctx, s.id, new Store.Mut() {
                    @Override public void apply(Sms x) { x.targets.put(p.id, 2); }
                });
            }
        }

        Api.put(p.dbUrl, "readers/" + p.key + "/lastSeen", "\"" + fmt(System.currentTimeMillis()) + "\"");
        return sent;
    }

    /**
     * If a TrxID was used in one project, close it in every other project that also received it,
     * so the same payment cannot be credited twice. (Not instant: runs on each sync.)
     */
    private static void crossBlock(Context ctx) throws IOException {
        Map<String, Project> projects = new HashMap<>();
        for (Project p : Projects.all(ctx)) projects.put(p.id, p);
        for (Sms s : Store.all(ctx)) {
            if (!s.isPayment() || !s.isUsed()) continue;
            for (Map.Entry<String, Integer> e : new HashMap<>(s.targets).entrySet()) {
                final String pid = e.getKey();
                int st = e.getValue();
                if (st == 2 || st == 3) continue;
                if (st == 0) {
                    Store.update(ctx, s.id, new Store.Mut() { @Override public void apply(Sms x) { x.targets.put(pid, 3); } });
                    continue;
                }
                Project p = projects.get(pid);
                if (p == null) continue;
                Api.put(p.dbUrl, "sms_inbox/" + s.trx + "/used", "true");
                Api.put(p.dbUrl, "sms_inbox/" + s.trx + "/usedBy", "\"other-project\"");
                Store.update(ctx, s.id, new Store.Mut() { @Override public void apply(Sms x) { x.targets.put(pid, 3); } });
            }
        }
    }

    public static String errorText(Exception e) {
        if (e instanceof HttpError) return "সার্ভার এরর (" + ((HttpError) e).code + ")";
        if (e instanceof KeyDisabled) return "Key বন্ধ বা ডিলিট করা হয়েছে";
        return "ইন্টারনেট সংযোগ নেই";
    }

    private static String fmt(long ms) {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).format(new Date(ms));
    }
}
