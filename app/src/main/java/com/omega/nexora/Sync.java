package com.omega.nexora;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Single-owner offline-first SMS ingestion and fail-closed project synchronization.
 *
 * Guarantees:
 * - Each SMS is stored locally in encrypted Room/Store storage before remote sync attempts.
 * - Each SMS has at most one authoritative owner project (ASSIGNED), or no owner.
 * - OTP, PIN, verification codes, and passwords are NEVER uploaded even when broad SMS capture
 *   consent is enabled.
 * - Deleted project tombstones block mid-flight and post-deletion uploads while preserving
 *   sibling projects and server-side one-time key non-reuse.
 */
public final class Sync {
    private Sync() {}

    private static final ReentrantLock LOCK = new ReentrantLock();
    private static final int SUPABASE_BATCH_SIZE = 40;

    static {
        Projects.setDeletionObserver((c, projectId) -> {
            Store.quarantineDeletedProject(c, projectId);
            SyncScheduler.cancelProjectWork(c, projectId);
        });
    }

    /** Called for every incoming SMS (on a background thread). Stores locally first, schedules/runs sync. */
    public static void handle(Context ctx, String address, String body, int slot) {
        boolean stored = ingest(ctx, address, body, System.currentTimeMillis(), slot);
        if (stored) {
            SyncScheduler.enqueueImmediate(ctx);
        }
        if (LOCK.tryLock()) {
            LOCK.unlock();
            try { flush(ctx); } catch (Exception ignored) { }
        }
    }

    /**
     * Parses, redacts/filters, and routes one SMS using strict single-owner rules.
     * In default PAYMENT_ONLY scope, rejects non-payment, OTP/PIN, debit, and promo SMS.
     * When explicit ALL_ELIGIBLE_SMS consent is enabled, OTP/PIN/auth SMS are locally quarantined
     * with redacted previews and NEVER queued for upload.
     */
    public static boolean ingest(Context ctx, String address, String body, long time, int slot) {
        String provider = SmsParser.provider(address);
        SmsParser.Payment pay = provider != null ? SmsParser.parse(body) : null;
        boolean validPayment = provider != null && SmsParser.isValidForQueue(provider, pay);

        if (!validPayment) {
            if (!SmsScopePolicy.isAllEligibleEnabled(ctx)) {
                return false;
            }
            if (SmsRedactor.isSensitiveOtpOrAuth(body)) {
                Sms blocked = new Sms(
                        time + "_" + (int) (Math.random() * 100000),
                        address,
                        SmsRedactor.redactPreview(body),
                        time,
                        provider != null ? provider : "sms",
                        "",
                        0.0,
                        "",
                        slot,
                        Sms.OwnershipState.UNASSIGNED,
                        "",
                        Sms.SYNC_AUTH_BLOCKED,
                        0
                );
                blocked.scopeCategory = SmsRedactor.CAT_SENSITIVE_BLOCKED;
                blocked.lifecycle = Sms.SyncLifecycle.BLOCKED;
                return Store.add(ctx, blocked);
            }
            // Non-payment general SMS under broad scope: never uploaded as fake payment
            Sms info = new Sms(
                    time + "_" + (int) (Math.random() * 100000),
                    address,
                    SmsRedactor.redactPreview(body),
                    time,
                    provider != null ? provider : "sms",
                    "",
                    0.0,
                    "",
                    slot,
                    Sms.OwnershipState.UNASSIGNED,
                    "",
                    Sms.SYNC_PENDING,
                    0
            );
            info.scopeCategory = SmsRedactor.CAT_GENERAL_ELIGIBLE;
            info.lifecycle = Sms.SyncLifecycle.UNASSIGNED;
            return Store.add(ctx, info);
        }

        if (SmsRedactor.isSensitiveOtpOrAuth(body)) {
            return false;
        }

        List<Project> eligibleProjects = new ArrayList<>();
        for (Project p : Projects.all(ctx)) {
            if (!Projects.isDeleted(ctx, p.id)) {
                eligibleProjects.add(p);
            }
        }

        ProjectRouter.RoutingDecision decision = ProjectRouter.route(provider, slot, eligibleProjects);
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
        sms.scopeCategory = SmsRedactor.CAT_PAYMENT_CREDIT;
        return Store.add(ctx, sms);
    }

    /** Synchronize each active non-deleted project independently within its own strict isolation boundary. */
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

        List<Sms> snapshot = Store.all(ctx);
        if (Store.isIntegrityFailed()) {
            String m = loc.getString(R.string.sync_err_storage_integrity);
            Prefs.setError(ctx, m);
            return new SyncResult(false, m);
        }

        List<Project> projects = new ArrayList<>();
        for (Project p : Projects.all(ctx)) {
            if (p.active && !Projects.isDeleted(ctx, p.id)) {
                projects.add(p);
            }
        }
        if (projects.isEmpty()) {
            String m = loc.getString(R.string.sync_err_no_active_projects);
            Prefs.setError(ctx, m);
            return new SyncResult(false, m);
        }

        int sent = 0;
        List<String> errors = new ArrayList<>();
        for (final Project p : projects) {
            if (Projects.isDeleted(ctx, p.id)) {
                Store.quarantineDeletedProject(ctx, p.id);
                continue;
            }
            BackendAuthorization.AuthStatus authStatus = BackendAuthorization.evaluate(p);
            if (authStatus == BackendAuthorization.AuthStatus.REAUTH_REQUIRED) {
                Projects.update(ctx, p.id, x -> {
                    x.lastError = BackendAuthorization.CODE_REAUTH_REQUIRED;
                    x.syncStateLabel = "REAUTH_REQUIRED";
                });
                errors.add(loc.getString(R.string.sync_project_error_fmt, p.name, BackendAuthorization.CODE_REAUTH_REQUIRED));
                continue;
            }
            if (authStatus == BackendAuthorization.AuthStatus.SYNC_AUTHORIZATION_BLOCKED) {
                Projects.update(ctx, p.id, x -> {
                    x.lastError = BackendAuthorization.CODE_BLOCKED;
                    x.syncStateLabel = "AUTH_BLOCKED";
                });
                errors.add(loc.getString(R.string.sync_project_error_fmt, p.name, BackendAuthorization.CODE_BLOCKED));
                continue;
            }

            try {
                sent += syncAuthorizedProject(ctx, p, snapshot);
                if (!Projects.isDeleted(ctx, p.id)) {
                    Projects.update(ctx, p.id, x -> {
                        x.lastOk = System.currentTimeMillis();
                        x.lastError = "";
                        x.syncStateLabel = "SYNCED";
                    });
                }
            } catch (IOException e) {
                final String m = errorText(loc, e);
                if (!Projects.isDeleted(ctx, p.id)) {
                    Projects.update(ctx, p.id, x -> {
                        x.lastError = m;
                        x.syncStateLabel = "RETRY_REQUIRED";
                    });
                }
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
     * an authenticated project-scoped contract and project has not been deleted.
     * Never writes to another project and never transmits raw SMS body text.
     */
    static int syncAuthorizedProject(Context ctx, final Project p, List<Sms> snapshot) throws IOException {
        if (Projects.isDeleted(ctx, p.id)) {
            Store.quarantineDeletedProject(ctx, p.id);
            return 0;
        }
        if (!BackendAuthorization.canUploadSms(p)) {
            throw new IOException(BackendAuthorization.CODE_BLOCKED);
        }

        List<Sms> pendingForProject = new ArrayList<>();
        for (Sms s : snapshot) {
            if (s.isAssignedTo(p.id) && s.canEnterUploadQueue()) {
                pendingForProject.add(s);
            }
        }

        if (p.isSupabaseBackend()) {
            return syncSupabaseProjectBatch(ctx, p, pendingForProject);
        }

        int sent = 0;
        for (Sms s : pendingForProject) {
            if (Projects.isDeleted(ctx, p.id)) {
                Store.quarantineDeletedProject(ctx, p.id);
                return sent;
            }
            String seal = IntegritySeal.compute(p.backendProjectId, s.trx, s.method, s.amount, s.time);
            try {
                Api.putProjectScopedPayment(p, s, seal);
                Store.updateForOwner(ctx, s.id, p.id, x -> x.markUploadedForOwner(p.id, s.trx));
                sent++;
            } catch (IOException ioe) {
                Store.updateForOwner(ctx, s.id, p.id, x -> x.markRetryRequiredForOwner(p.id, "NETWORK_RETRY"));
                throw ioe;
            }
        }

        int checked = 0;
        for (Sms s : Store.all(ctx)) {
            if (Projects.isDeleted(ctx, p.id)) break;
            if (checked >= 40) break;
            if (!s.isAssignedTo(p.id) || s.syncState != Sms.SYNC_UPLOADED) continue;
            checked++;
            String usedVal = Api.get(p.resolvedHttpsEndpoint(),
                    "projects/" + p.backendProjectId + "/payments/" + s.trx + "/used", p.authToken);
            if ("true".equals(usedVal)) {
                Store.updateForOwner(ctx, s.id, p.id, x -> x.markUsedForOwner(p.id));
            }
        }

        if (!Projects.isDeleted(ctx, p.id) && p.key != null && !p.key.trim().isEmpty()) {
            Api.sendHeartbeat(p.resolvedHttpsEndpoint(), p.backendProjectId, p.key,
                    fmt(System.currentTimeMillis()), p.authToken);
        }
        return sent;
    }

    private static int syncSupabaseProjectBatch(Context ctx, Project p, List<Sms> pendingForProject) throws IOException {
        if (pendingForProject.isEmpty()) return 0;
        String deviceId = Prefs.installationDeviceId(ctx);
        int sent = 0;
        for (int start = 0; start < pendingForProject.size(); start += SUPABASE_BATCH_SIZE) {
            if (Projects.isDeleted(ctx, p.id)) {
                Store.quarantineDeletedProject(ctx, p.id);
                return sent;
            }
            int end = Math.min(pendingForProject.size(), start + SUPABASE_BATCH_SIZE);
            List<Sms> chunk = pendingForProject.subList(start, end);
            Map<String, String> seals = new HashMap<>(chunk.size());
            Map<String, Sms> byIdemp = new HashMap<>(chunk.size());
            for (Sms s : chunk) {
                seals.put(s.id, IntegritySeal.compute(p.backendProjectId, s.trx, s.method, s.amount, s.time));
                byIdemp.put(s.idempotencyKey, s);
            }
            try {
                JSONArray acks = Api.putProjectScopedBatchSupabase(p, chunk, seals, deviceId);
                if (Projects.isDeleted(ctx, p.id)) {
                    Store.quarantineDeletedProject(ctx, p.id);
                    return sent;
                }
                for (int i = 0; i < acks.length(); i++) {
                    JSONObject ack = acks.optJSONObject(i);
                    if (ack == null) continue;
                    String idemp = ack.optString("idempotencyKey", "");
                    String status = ack.optString("status", "");
                    String serverId = ack.optString("serverId", "");
                    boolean used = ack.optBoolean("used", false);
                    Sms item = byIdemp.get(idemp);
                    if (item == null) continue;
                    if ("SYNCED".equals(status) || "DUPLICATE_SYNCED".equals(status)) {
                        Store.updateForOwner(ctx, item.id, p.id, x -> {
                            x.markUploadedForOwner(p.id, serverId);
                            if (used) x.markUsedForOwner(p.id);
                        });
                        sent++;
                    } else {
                        String err = ack.optString("error", "REJECTED");
                        Store.updateForOwner(ctx, item.id, p.id, x -> x.markRetryRequiredForOwner(p.id, err));
                    }
                }
            } catch (IOException ioe) {
                for (Sms s : chunk) {
                    Store.updateForOwner(ctx, s.id, p.id, x -> x.markRetryRequiredForOwner(p.id, "BATCH_RETRY"));
                }
                throw ioe;
            }
        }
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
