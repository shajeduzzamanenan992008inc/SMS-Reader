package com.omega.nexora;

import android.content.Context;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Single-owner SMS ingestion and fail-closed project synchronization.
 *
 * Guarantees:
 * - Each SMS has at most one authoritative owner project (ASSIGNED), or no owner
 *   (UNASSIGNED, AMBIGUOUS, LEGACY_UNVERIFIED).
 * - Only validated incoming CREDIT payments with ASSIGNED ownership may enter upload queue.
 * - Cross-project writes, used/usedBy propagation, and duplicate sharing are eliminated.
 * - Without an authenticated, project-scoped backend authorization contract, uploads fail
 *   closed with SYNC_AUTHORIZATION_BLOCKED and perform zero unauthorized DB writes.
 */
public final class Sync {
    private Sync() {}

    private static final ReentrantLock LOCK = new ReentrantLock();

    /** Called for every incoming SMS (on a background thread). Stores locally first, syncs best-effort. */
    public static void handle(Context ctx, String address, String body, int slot) {
        ingest(ctx, address, body, System.currentTimeMillis(), slot);
        if (LOCK.tryLock()) {
            LOCK.unlock();
            try { flush(ctx); } catch (Exception ignored) { }
        }
    }

    /**
     * Parses and routes one SMS using strict single-owner rules.
     * Rejects non-provider senders, OTP/PIN/login alerts, debits, failed, and promotional SMS.
     */
    public static boolean ingest(Context ctx, String address, String body, long time, int slot) {
        String provider = SmsParser.provider(address);
        if (provider == null) return false;

        SmsParser.Payment pay = SmsParser.parse(body);
        if (!SmsParser.isValidForQueue(provider, pay)) {
            return false;
        }

        ProjectRouter.RoutingDecision decision = ProjectRouter.route(provider, slot, Projects.all(ctx));
        Sms sms = new Sms(
                time + "_" + (int) (Math.random() * 100000),
                address,
                body,
                time,
                provider,
                pay.trx,
                pay.amount,
                pay.from,
                slot,
                decision.state,
                decision.ownerProjectId,
                Sms.SYNC_PENDING,
                decision.matchingCount
        );
        return Store.add(ctx, sms);
    }

    /** Synchronize each active project independently within its own strict isolation boundary. */
    public static SyncResult flush(Context ctx) {
        LOCK.lock();
        try { return flushLocked(ctx); } finally { LOCK.unlock(); }
    }

    private static SyncResult flushLocked(Context ctx) {
        Context loc = LocaleManager.wrap(ctx);
        try { SmsInbox.scan(ctx); } catch (Exception ignored) { }

        Brand.IntegrityStatus brandStatus = Brand.status(ctx);
        if (brandStatus == Brand.IntegrityStatus.RELEASE_CERTIFICATE_NOT_CONFIGURED) {
            String m = Brand.CODE_RELEASE_CERT_MISSING;
            Prefs.setError(ctx, m);
            return new SyncResult(false, m);
        }
        if (!Brand.valid(ctx)) {
            return new SyncResult(false, loc.getString(R.string.sync_err_invalid_app));
        }

        // Load store and fail closed if encrypted storage or legacy migration integrity failed
        List<Sms> snapshot = Store.all(ctx);
        if (Store.isIntegrityFailed()) {
            String m = loc.getString(R.string.sync_err_storage_integrity);
            Prefs.setError(ctx, m);
            return new SyncResult(false, m);
        }

        List<Project> projects = new ArrayList<>();
        for (Project p : Projects.all(ctx)) {
            if (p.active) projects.add(p);
        }
        if (projects.isEmpty()) {
            String m = loc.getString(R.string.sync_err_no_active_projects);
            Prefs.setError(ctx, m);
            return new SyncResult(false, m);
        }

        int sent = 0;
        List<String> errors = new ArrayList<>();
        for (final Project p : projects) {
            BackendAuthorization.AuthStatus authStatus = BackendAuthorization.evaluate(p);
            if (authStatus == BackendAuthorization.AuthStatus.REAUTH_REQUIRED) {
                Projects.update(ctx, p.id, x -> x.lastError = BackendAuthorization.CODE_REAUTH_REQUIRED);
                errors.add(loc.getString(R.string.sync_project_error_fmt, p.name, BackendAuthorization.CODE_REAUTH_REQUIRED));
                continue;
            }
            if (authStatus == BackendAuthorization.AuthStatus.SYNC_AUTHORIZATION_BLOCKED) {
                Projects.update(ctx, p.id, x -> x.lastError = BackendAuthorization.CODE_BLOCKED);
                errors.add(loc.getString(R.string.sync_project_error_fmt, p.name, BackendAuthorization.CODE_BLOCKED));
                continue;
            }

            try {
                sent += syncAuthorizedProject(ctx, p, snapshot);
                Projects.update(ctx, p.id, x -> {
                    x.lastOk = System.currentTimeMillis();
                    x.lastError = "";
                });
            } catch (IOException e) {
                final String m = errorText(loc, e);
                Projects.update(ctx, p.id, x -> x.lastError = m);
                errors.add(loc.getString(R.string.sync_project_error_fmt, p.name, m));
            }
        }

        if (errors.isEmpty()) {
            Prefs.setOk(ctx);
            return new SyncResult(true, loc.getResources().getQuantityString(
                    R.plurals.sync_success_plurals, sent, Ui.count(loc, sent)));
        }
        StringBuilder sb = new StringBuilder();
        for (String e : errors) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(e);
        }
        Prefs.setError(ctx, sb.toString());
        return new SyncResult(false, sb.toString().replace("\n", "; "));
    }

    /**
     * Executes strictly project-scoped sync ONLY when BackendAuthorization confirms
     * an authenticated project-scoped contract. Never writes to another project.
     */
    static int syncAuthorizedProject(Context ctx, final Project p, List<Sms> snapshot) throws IOException {
        if (!BackendAuthorization.canUploadSms(p)) {
            throw new IOException(BackendAuthorization.CODE_BLOCKED);
        }
        int sent = 0;
        for (Sms s : snapshot) {
            if (!s.isAssignedTo(p.id) || !s.canEnterUploadQueue()) continue;
            String seal = IntegritySeal.compute(p.backendProjectId, s.trx, s.method, s.amount, s.time);
            Api.putProjectScopedPayment(p, s, seal);
            Store.updateForOwner(ctx, s.id, p.id, x -> x.markUploadedForOwner(p.id));
            sent++;
        }

        int checked = 0;
        for (Sms s : Store.all(ctx)) {
            if (checked >= 40) break;
            if (!s.isAssignedTo(p.id) || s.syncState != Sms.SYNC_UPLOADED) continue;
            checked++;
            String usedVal = Api.get(p.dbUrl, "projects/" + p.backendProjectId + "/payments/" + s.trx + "/used", p.authToken);
            if ("true".equals(usedVal)) {
                Store.updateForOwner(ctx, s.id, p.id, x -> x.markUsedForOwner(p.id));
            }
        }

        Api.sendHeartbeat(p.dbUrl, p.backendProjectId, p.key, fmt(System.currentTimeMillis()), p.authToken);
        return sent;
    }

    public static String errorText(Context ctx, Exception e) {
        Context loc = LocaleManager.wrap(ctx);
        if (e instanceof HttpError) return loc.getString(R.string.err_http_server_fmt, ((HttpError) e).code);
        if (e instanceof KeyDisabled) return loc.getString(R.string.err_key_disabled);
        return loc.getString(R.string.err_no_internet);
    }

    static String fmt(long ms) {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).format(new Date(ms));
    }
}
