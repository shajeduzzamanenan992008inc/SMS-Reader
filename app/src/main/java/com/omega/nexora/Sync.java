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
 * Single-owner offline-first payment ingestion and fail-closed project synchronization.
 *
 * Guarantees:
 * - Strictly Payment-Only: OTP, PIN, auth codes, personal conversations, failed/reversed,
 *   promo, and unknown/unclassified messages fail closed and NEVER enter storage or sync.
 * - Pre-sync canonical identity & schema validation blocks sync on mismatch or invalid schema.
 * - Each payment has at most one authoritative owner project (ASSIGNED), or fails closed.
 * - Post-sync verified 8-point local raw-payload cleanup runs cleanly inside Store/LocalCleanupManager.
 */
public final class Sync {
    private Sync() {}

    private static final ReentrantLock LOCK = new ReentrantLock();
    private static final int SUPABASE_BATCH_SIZE = 40;
    private static final long SCHEMA_CHECK_TTL_MS = 300_000L;
    private static final int MIN_SCHEMA_VERSION = 6;
    private static final int PREFLIGHT_SCHEMA_VERSION = 7;
    private static final String PREF_RETRY_AFTER_PREFIX = "sync_retry_after_";

    static String retryAfterKey(String projectId) {
        return PREF_RETRY_AFTER_PREFIX + (projectId != null ? projectId.trim() : "");
    }

    static long retryAfterRemainingMs(Context ctx, String projectId) {
        if (ctx == null || projectId == null || projectId.trim().isEmpty()) return 0L;
        long until = Prefs.sp(ctx).getLong(retryAfterKey(projectId), 0L);
        return Math.max(0L, until - System.currentTimeMillis());
    }

    static {
        Projects.setDeletionObserver((c, projectId) -> {
            Store.quarantineDeletedProject(c, projectId);
            SyncScheduler.cancelProjectWork(c, projectId);
        });
    }

    /** Called for every incoming SMS (on a background thread). Stores locally first, schedules/runs sync. */
    public static void handle(Context ctx, String address, String body, int slot) {
        handle(ctx, address, body, System.currentTimeMillis(), slot);
    }

    public static void handle(Context ctx, String address, String body, long receivedAt, Integer slot) {
        handle(ctx, address, body, receivedAt, slot != null ? slot : 0);
    }

    /** Preserve the SMS-DELIVER timestamp instead of substituting receiver processing time. */
    public static void handle(Context ctx, String address, String body, long receivedAt, int slot) {
        if (!ingest(ctx, address, body, receivedAt, slot)) return;
        SyncScheduler.enqueueImmediate(ctx);
        if (LOCK.tryLock()) {
            try { flushLocked(ctx); } catch (Exception ignored) { } finally { LOCK.unlock(); }
        }
    }

    /**
     * Parses and routes one incoming SMS strictly under PAYMENT_ONLY rules.
     * Non-payment, personal, OTP/PIN/auth, failed/reversed, promo, and unclassified SMS
     * fail closed immediately without touching local storage or sync queues.
     */
    public static boolean ingest(Context ctx, String address, String body, long time, Integer slot) {
        return ingest(ctx, address, body, time, slot != null ? slot : 0);
    }

    public static boolean ingest(Context ctx, String address, String body, long time, int slot) {
        if (SmsRedactor.isSensitiveOtpOrAuth(body)) {
            return false;
        }
        String provider = SmsParser.provider(address);
        SmsParser.Payment pay = provider != null ? SmsParser.parse(body) : null;
        boolean validPayment = provider != null && SmsParser.isValidForQueue(provider, pay);

        if (!validPayment) {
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
        sms.transactionType = pay.transactionType;
        sms.direction = pay.direction;
        sms.currency = pay.currency;
        sms.receiverNumber = pay.receiverNumber;
        sms.accountNumber = pay.accountNumber;
        sms.balance = pay.balance;
        sms.transactionAt = pay.transactionAt;
        sms.originalTimezone = pay.originalTimezone;
        sms.sourceType = Sms.SOURCE_SMS;
        sms.scopeCategory = "DEBIT".equalsIgnoreCase(pay.direction)
                ? "PAYMENT_DEBIT" : SmsRedactor.CAT_PAYMENT_CREDIT;
        return Store.add(ctx, sms);
    }

    /** Synchronize each active non-deleted project independently within its own strict isolation boundary. */
    public static SyncResult flush(Context ctx) {
        LOCK.lock();
        try { return flushLocked(ctx); } finally { LOCK.unlock(); }
    }

    private static SyncResult flushLocked(Context ctx) {
        Api.initAuthContext(ctx);
        Context loc = LocaleManager.wrap(ctx);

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

        try {
            if (SmsInbox.scan(ctx) > 0) {
                snapshot = Store.all(ctx);
            }
        } catch (Exception ignored) { }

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
            if (authStatus == BackendAuthorization.AuthStatus.IDENTITY_MISMATCH) {
                Projects.update(ctx, p.id, x -> {
                    x.lastError = BackendAuthorization.CODE_IDENTITY_MISMATCH;
                    x.schemaCheckStatus = "MISMATCH";
                    x.syncStateLabel = "IDENTITY_MISMATCH";
                });
                errors.add(loc.getString(R.string.sync_project_error_fmt, p.name, BackendAuthorization.CODE_IDENTITY_MISMATCH));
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

            long retryRemaining = retryAfterRemainingMs(ctx, p.id);
            if (retryRemaining > 0L) {
                final String m = loc.getString(R.string.err_rate_limited_retry_fmt,
                        Ui.count(loc, (int) ((retryRemaining + 999L) / 1000L)));
                errors.add(loc.getString(R.string.sync_project_error_fmt, p.name, m));
                Projects.update(ctx, p.id, x -> {
                    x.lastError = m;
                    x.syncStateLabel = "RETRY_REQUIRED";
                });
                continue;
            }

            try {
                sent += syncAuthorizedProject(ctx, p, snapshot);
                if (!Projects.isDeleted(ctx, p.id)) {
                    Prefs.sp(ctx).edit().remove(retryAfterKey(p.id)).apply();
                    Projects.update(ctx, p.id, x -> {
                        x.lastOk = System.currentTimeMillis();
                        x.lastError = "";
                        x.syncStateLabel = "SYNCED";
                    });
                }
            } catch (HttpError he) {
                if (Projects.isDeleted(ctx, p.id)) {
                    Store.quarantineDeletedProject(ctx, p.id);
                } else if (he.code == 401) {
                    // Authoritative 401 means the credential is no longer valid: block sync
                    // until re-authentication; pending SMS stay queued locally.
                    Projects.requireSupabaseReauth(ctx, p.id, BackendAuthorization.CODE_REAUTH_REQUIRED);
                    errors.add(loc.getString(R.string.sync_project_error_fmt, p.name, BackendAuthorization.CODE_REAUTH_REQUIRED));
                } else if (he.code == 403) {
                    // 403 is an authorization/permission denial, NOT an expired login. Never
                    // clear the token or treat it as ordinary re-auth expiry.
                    final String m = BackendAuthorization.CODE_PERMISSION_DENIED;
                    Projects.update(ctx, p.id, x -> {
                        x.lastError = m;
                        x.syncStateLabel = "AUTH_BLOCKED";
                    });
                    errors.add(loc.getString(R.string.sync_project_error_fmt, p.name, m));
                } else if (he.code == 429) {
                    if (he.retryAfterSeconds > 0) {
                        Prefs.sp(ctx).edit().putLong(
                                retryAfterKey(p.id),
                                System.currentTimeMillis() + he.retryAfterSeconds * 1000L).apply();
                    }
                    final String m = errorText(loc, he);
                    Projects.update(ctx, p.id, x -> {
                        x.lastError = m;
                        x.syncStateLabel = "RETRY_REQUIRED";
                    });
                    errors.add(loc.getString(R.string.sync_project_error_fmt, p.name, m));
                } else {
                    final String m = errorText(loc, he);
                    Projects.update(ctx, p.id, x -> {
                        x.lastError = m;
                        x.syncStateLabel = "RETRY_REQUIRED";
                    });
                    errors.add(loc.getString(R.string.sync_project_error_fmt, p.name, m));
                }
            } catch (IOException e) {
                final String m = errorText(loc, e);
                if (!Projects.isDeleted(ctx, p.id)) {
                    Projects.update(ctx, p.id, x -> {
                        x.lastError = m;
                        x.syncStateLabel = "RETRY_REQUIRED";
                    });
                    errors.add(loc.getString(R.string.sync_project_error_fmt, p.name, m));
                } else {
                    Store.quarantineDeletedProject(ctx, p.id);
                }
            } catch (SecurityException se) {
                if (Projects.isDeleted(ctx, p.id)) {
                    Store.quarantineDeletedProject(ctx, p.id);
                } else {
                    String errCode = (se.getMessage() != null && !se.getMessage().isEmpty())
                            ? se.getMessage() : BackendAuthorization.CODE_BLOCKED;
                    Projects.update(ctx, p.id, x -> {
                        x.lastError = errCode;
                        x.syncStateLabel = errCode;
                    });
                    errors.add(loc.getString(R.string.sync_project_error_fmt, p.name, errCode));
                }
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

    /** Validates schema readiness and canonical identity alignment for Supabase projects before syncing. */
    static boolean verifySchemaAndIdentityNow(Context ctx, Project p) throws IOException {
        if (p == null || !p.isSupabaseBackend()) return true;
        Api.initAuthContext(ctx);
        JSONObject res = Api.inspectSupabaseSchema(p);
        if (!res.optBoolean("ok", false)) {
            final String diag = summarizeSchemaDiagnostics(res);
            Projects.update(ctx, p.id, x -> {
                x.schemaCheckStatus = "FAILED";
                x.lastError = diag.isEmpty()
                        ? BackendAuthorization.CODE_SCHEMA_INVALID
                        : BackendAuthorization.CODE_SCHEMA_INVALID + ": " + diag;
            });
            throw new SecurityException(diag.isEmpty()
                    ? BackendAuthorization.CODE_SCHEMA_INVALID
                    : BackendAuthorization.CODE_SCHEMA_INVALID + ": " + diag);
        }
        // Never assume schema version 0 is valid. A required schema_version and identity
        // object must be present in the server response; otherwise fail closed.
        if (!res.has("schema_version") || res.isNull("schema_version")) {
            throw schemaVerificationFailure(ctx, p, BackendAuthorization.CODE_SCHEMA_INVALID);
        }
        int ver = res.optInt("schema_version", -1);
        if (ver < MIN_SCHEMA_VERSION) {
            throw schemaVerificationFailure(ctx, p, BackendAuthorization.CODE_SCHEMA_INVALID);
        }
        JSONObject idObj = res.optJSONObject("identity");
        if (idObj == null) {
            throw schemaVerificationFailure(ctx, p, BackendAuthorization.CODE_SCHEMA_INVALID);
        }
        String serverProjId = ReaderActivation.optNullableString(idObj, "project_id");
        String serverProjName = ReaderActivation.optNullableString(idObj, "project_name");
        String serverReaderId = ReaderActivation.optNullableString(idObj, "reader_id");
        // Keep nullable reader_name strictly empty if omitted; never fabricate
        String serverReaderName = ReaderActivation.optNullableString(idObj, "reader_name");
        String serverKeyId = ReaderActivation.optNullableString(idObj, "reader_key_id");
        String serverActStatus = ReaderActivation.optNullableString(idObj, "activation_status");
        String serverKeyStatus = ReaderActivation.optNullableString(idObj, "key_status");
        String serverProvider = ReaderActivation.optNullableString(idObj, "database_provider");

        if (serverProjId.isEmpty() || serverProjName.isEmpty()) {
            throw schemaVerificationFailure(ctx, p, BackendAuthorization.CODE_SCHEMA_INVALID);
        }
        // Migration 0007 enforces a non-empty canonical reader_name; version 6 deployments
        // may still omit it (kept strictly empty, never fabricated).
        if (ver >= PREFLIGHT_SCHEMA_VERSION && serverReaderName.isEmpty()) {
            throw schemaVerificationFailure(ctx, p, BackendAuthorization.CODE_SCHEMA_INVALID);
        }
        if (!serverProjId.equals(p.backendProjectId)) {
            Projects.update(ctx, p.id, x -> {
                x.schemaCheckStatus = "MISMATCH";
                x.lastError = BackendAuthorization.CODE_IDENTITY_MISMATCH;
            });
            throw new SecurityException(BackendAuthorization.CODE_IDENTITY_MISMATCH);
        }
        if (p.name != null && !serverProjName.equals(p.name.trim())) {
            Projects.update(ctx, p.id, x -> {
                x.canonicalProjectName = serverProjName;
                x.schemaCheckStatus = "MISMATCH";
                x.lastError = BackendAuthorization.CODE_IDENTITY_MISMATCH;
            });
            throw new SecurityException(BackendAuthorization.CODE_IDENTITY_MISMATCH);
        }
        if (!serverReaderId.isEmpty() && p.readerId != null && !p.readerId.trim().isEmpty()
                && !serverReaderId.equals(p.readerId.trim())) {
            Projects.update(ctx, p.id, x -> {
                x.schemaCheckStatus = "MISMATCH";
                x.lastError = BackendAuthorization.CODE_IDENTITY_MISMATCH;
            });
            throw new SecurityException(BackendAuthorization.CODE_IDENTITY_MISMATCH);
        }
        if (p.readerName != null && !p.readerName.trim().isEmpty()
                && !serverReaderName.equals(p.readerName.trim())) {
            Projects.update(ctx, p.id, x -> {
                x.schemaCheckStatus = "MISMATCH";
                x.lastError = BackendAuthorization.CODE_IDENTITY_MISMATCH;
            });
            throw new SecurityException(BackendAuthorization.CODE_IDENTITY_MISMATCH);
        }
        if ("REVOKED".equalsIgnoreCase(serverKeyStatus)
                || "DELETED".equalsIgnoreCase(serverActStatus)
                || "INACTIVE".equalsIgnoreCase(serverActStatus)) {
            Projects.update(ctx, p.id, x -> {
                x.activationStatus = serverActStatus;
                x.keyStatus = serverKeyStatus;
                x.schemaCheckStatus = "MISMATCH";
                x.lastError = BackendAuthorization.CODE_IDENTITY_MISMATCH;
            });
            throw new SecurityException(BackendAuthorization.CODE_IDENTITY_MISMATCH);
        }

        Projects.update(ctx, p.id, x -> {
            x.canonicalProjectName = serverProjName;
            if (!serverReaderId.isEmpty()) x.readerId = serverReaderId;
            x.readerName = serverReaderName;
            if (!serverKeyId.isEmpty()) x.readerKeyId = serverKeyId;
            if (!serverActStatus.isEmpty()) x.activationStatus = serverActStatus;
            if (!serverKeyStatus.isEmpty()) x.keyStatus = serverKeyStatus;
            if (!serverProvider.isEmpty()) x.databaseProvider = serverProvider;
            x.schemaVersion = ver;
            x.lastValidatedAt = System.currentTimeMillis();
            x.schemaCheckStatus = "VERIFIED";
            x.updatedAt = System.currentTimeMillis();
        });
        return true;
    }

    private static SecurityException schemaVerificationFailure(Context ctx, Project p, String code) {
        Projects.update(ctx, p.id, x -> {
            x.schemaCheckStatus = "FAILED";
            x.lastError = code;
        });
        return new SecurityException(code);
    }

    static String summarizeSchemaDiagnostics(JSONObject res) {
        if (res == null) return "";
        StringBuilder sb = new StringBuilder();
        appendDiagArray(sb, "tables", res.optJSONArray("missing_tables"));
        appendDiagArray(sb, "cols", res.optJSONArray("missing_columns"));
        appendDiagArray(sb, "types", res.optJSONArray("invalid_column_types"));
        appendDiagArray(sb, "nullable", res.optJSONArray("nullable_violations"));
        appendDiagArray(sb, "constraints", res.optJSONArray("missing_constraints"));
        appendDiagArray(sb, "indexes", res.optJSONArray("missing_indexes"));
        return sb.toString();
    }

    private static void appendDiagArray(StringBuilder sb, String label, JSONArray arr) {
        if (arr == null || arr.length() == 0) return;
        if (sb.length() > 0) sb.append("; ");
        sb.append(label).append("=[");
        for (int i = 0; i < arr.length(); i++) {
            if (i > 0) sb.append(",");
            sb.append(arr.optString(i, ""));
        }
        sb.append("]");
    }

    /** Verifies live reader authorization via GET /api/v1/reader/status or Universal Key /api/v1/access/authenticate and fails closed on 401/403/410. */
    static boolean verifyPlatformStatusNow(Context ctx, Project p) throws IOException {
        if (p == null) return true;
        if (p.hasUniversalPlatformCredential()) {
            try {
                String model = android.os.Build.MODEL != null ? android.os.Build.MODEL : "Android";
                JSONObject auth = Api.authenticateUniversalKey(
                        p.keyPlatformUrl, p.key, "device_access", p.backendProjectId,
                        Prefs.installationDeviceId(ctx), "NexOra-Reader", model, "android");
                if (!auth.optBoolean("authenticated", false)) {
                    Projects.revokePlatformSession(ctx, p.id, "INVALID_KEY");
                    throw new SecurityException("INVALID_KEY");
                }
                JSONObject projObj = auth.optJSONObject("project");
                JSONObject keyObj = auth.optJSONObject("key");
                String srvPid = projObj != null ? ReaderActivation.optNullableString(projObj, "id") : "";
                String srvName = projObj != null ? ReaderActivation.optNullableString(projObj, "name") : "";
                String srvPerms = keyObj != null ? ReaderActivation.joinPermissions(keyObj.optJSONArray("permissions")) : "";
                String srvTypeName = keyObj != null ? ReaderActivation.optNullableString(keyObj, "type_name") : "";
                if (!srvPid.isEmpty() && !srvPid.equals(p.backendProjectId)) {
                    Projects.update(ctx, p.id, x -> {
                        x.schemaCheckStatus = "MISMATCH";
                        x.lastError = BackendAuthorization.CODE_IDENTITY_MISMATCH;
                    });
                    throw new SecurityException(BackendAuthorization.CODE_IDENTITY_MISMATCH);
                }
                if (!srvPerms.isEmpty() && !ReaderActivation.hasPermissionToken(srvPerms, "device_access")) {
                    Projects.revokePlatformSession(ctx, p.id, BackendAuthorization.CODE_PERMISSION_DENIED);
                    throw new SecurityException(BackendAuthorization.CODE_PERMISSION_DENIED);
                }
                Projects.update(ctx, p.id, x -> {
                    if (!srvName.isEmpty()) x.canonicalProjectName = srvName;
                    if (!srvPerms.isEmpty()) x.keyPermissions = srvPerms;
                    if (!srvTypeName.isEmpty()) x.keyTypeName = srvTypeName;
                    x.activationStatus = "ACTIVE";
                    x.keyStatus = "ACTIVE";
                    x.lastValidatedAt = System.currentTimeMillis();
                    x.updatedAt = System.currentTimeMillis();
                });
                return true;
            } catch (HttpError he) {
                if (he.code == 401 || he.code == 403 || he.code == 410) {
                    String errCode = !he.serverErrorCode.isEmpty()
                            ? he.serverErrorCode
                            : (he.code == 401 ? "UNAUTHORIZED" : BackendAuthorization.CODE_INSTALLATION_REVOKED);
                    Projects.revokePlatformSession(ctx, p.id, errCode);
                    throw new SecurityException(errCode);
                }
                throw he;
            }
        }
        if (!p.hasPlatformCredential()) return true;
        try {
            JSONObject status = Api.checkPlatformStatus(p.keyPlatformUrl, p.deviceCredential);
            String st = ReaderActivation.optNullableString(status, "status");
            String srvPid = ReaderActivation.optNullableString(status, "project_id");
            String srvName = ReaderActivation.optNullableString(status, "project_name");
            String srvInst = ReaderActivation.optNullableString(status, "installation_id");
            if (!st.isEmpty() && !"authorized".equalsIgnoreCase(st) && !"ok".equalsIgnoreCase(st)) {
                Projects.revokePlatformSession(ctx, p.id, BackendAuthorization.CODE_INSTALLATION_REVOKED);
                throw new SecurityException(BackendAuthorization.CODE_INSTALLATION_REVOKED);
            }
            if (!srvPid.isEmpty() && !srvPid.equals(p.backendProjectId)) {
                Projects.update(ctx, p.id, x -> {
                    x.schemaCheckStatus = "MISMATCH";
                    x.lastError = BackendAuthorization.CODE_IDENTITY_MISMATCH;
                });
                throw new SecurityException(BackendAuthorization.CODE_IDENTITY_MISMATCH);
            }
            Projects.update(ctx, p.id, x -> {
                if (!srvName.isEmpty()) x.canonicalProjectName = srvName;
                if (!srvInst.isEmpty()) x.installationId = srvInst;
                x.activationStatus = "ACTIVE";
                x.lastValidatedAt = System.currentTimeMillis();
                x.updatedAt = System.currentTimeMillis();
            });
            return true;
        } catch (HttpError he) {
            if (he.code == 401 || he.code == 403 || he.code == 410) {
                String errCode = !he.serverErrorCode.isEmpty()
                        ? he.serverErrorCode
                        : (he.code == 401 ? "UNAUTHORIZED" : BackendAuthorization.CODE_INSTALLATION_REVOKED);
                Projects.revokePlatformSession(ctx, p.id, errCode);
                throw new SecurityException(errCode);
            }
            throw he;
        }
    }

    static int syncAuthorizedProject(Context ctx, final Project p, List<Sms> snapshot) throws IOException {
        if (Projects.isDeleted(ctx, p.id)) {
            Store.quarantineDeletedProject(ctx, p.id);
            return 0;
        }
        if (!BackendAuthorization.canUploadSms(p)) {
            throw new SecurityException(BackendAuthorization.CODE_BLOCKED);
        }

        if (p.hasPlatformCredential()) {
            if (!p.hasKeyPermission("device_access")) {
                Projects.revokePlatformSession(ctx, p.id, BackendAuthorization.CODE_PERMISSION_DENIED);
                throw new SecurityException(BackendAuthorization.CODE_PERMISSION_DENIED);
            }
            try {
                JSONObject hb = Api.sendPlatformHeartbeat(p.keyPlatformUrl, p.deviceCredential);
                String hbProjName = ReaderActivation.optNullableString(hb, "project_name");
                String hbProjId = ReaderActivation.optNullableString(hb, "project_id");
                if (!hbProjId.isEmpty() && !hbProjId.equals(p.backendProjectId)) {
                    Projects.update(ctx, p.id, x -> {
                        x.schemaCheckStatus = "MISMATCH";
                        x.lastError = BackendAuthorization.CODE_IDENTITY_MISMATCH;
                    });
                    throw new SecurityException(BackendAuthorization.CODE_IDENTITY_MISMATCH);
                }
                if (!hbProjName.isEmpty() && !hbProjName.equals(p.canonicalProjectName)) {
                    Projects.update(ctx, p.id, x -> x.canonicalProjectName = hbProjName);
                }
            } catch (HttpError he) {
                if (he.code == 401 || he.code == 403 || he.code == 410) {
                    String errCode = !he.serverErrorCode.isEmpty()
                            ? he.serverErrorCode
                            : (he.code == 401 ? "UNAUTHORIZED" : BackendAuthorization.CODE_INSTALLATION_REVOKED);
                    Projects.revokePlatformSession(ctx, p.id, errCode);
                    throw new SecurityException(errCode);
                }
                throw he;
            }
        } else if (p.hasUniversalPlatformCredential()) {
            if (!p.hasKeyPermission("device_access")) {
                Projects.revokePlatformSession(ctx, p.id, BackendAuthorization.CODE_PERMISSION_DENIED);
                throw new SecurityException(BackendAuthorization.CODE_PERMISSION_DENIED);
            }
            verifyPlatformStatusNow(ctx, p);
        }

        List<Sms> pendingForProject = new ArrayList<>();
        for (Sms s : snapshot) {
            if (s.isAssignedTo(p.id) && s.canEnterUploadQueue()) {
                pendingForProject.add(s);
            }
        }

        if (p.isSupabaseBackend()) {
            long now = System.currentTimeMillis();
            boolean needsSchemaValidation = !"VERIFIED".equals(p.schemaCheckStatus)
                    || p.schemaVersion < 6
                    || p.lastValidatedAt <= 0L
                    || (now - p.lastValidatedAt) > SCHEMA_CHECK_TTL_MS;
            if (needsSchemaValidation && !pendingForProject.isEmpty()) {
                verifySchemaAndIdentityNow(ctx, p);
            }
            return syncSupabaseProjectBatch(ctx, p, pendingForProject);
        }

        if (p.isNexoraPlatformBackend()) {
            if (!pendingForProject.isEmpty()) {
                throw new SecurityException(BackendAuthorization.CODE_BLOCKED);
            }
            return 0;
        }

        int sent = 0;
        List<String> verifiedCleanIds = new ArrayList<>();
        for (Sms s : pendingForProject) {
            if (Projects.isDeleted(ctx, p.id)) {
                Store.quarantineDeletedProject(ctx, p.id);
                return sent;
            }
            Store.updateForOwner(ctx, s.id, p.id, x -> x.markSyncingForOwner(p.id));
            String seal = IntegritySeal.compute(p.backendProjectId, s.trx, s.method, s.amount, s.time);
            try {
                Api.putProjectScopedPayment(p, s, seal);
                if (Projects.isDeleted(ctx, p.id)) {
                    Store.quarantineDeletedProject(ctx, p.id);
                    return sent;
                }
                Store.updateForOwner(ctx, s.id, p.id, x -> x.markUploadedForOwner(p.id, s.trx));
                verifiedCleanIds.add(s.id);
                sent++;
            } catch (HttpError he) {
                if (!Projects.isDeleted(ctx, p.id)) {
                    boolean terminal = isNonRetryableClientError(he.code);
                    Store.updateForOwner(ctx, s.id, p.id, x -> {
                        if (terminal) x.markFailedForOwner(p.id, "HTTP_" + he.code);
                        else x.markRetryRequiredForOwner(p.id, "HTTP_" + he.code);
                    });
                }
                throw he;
            } catch (IOException ioe) {
                if (!Projects.isDeleted(ctx, p.id)) {
                    Store.updateForOwner(ctx, s.id, p.id, x -> x.markRetryRequiredForOwner(p.id, "NETWORK_RETRY"));
                }
                throw ioe;
            }
        }
        if (!verifiedCleanIds.isEmpty()) {
            Store.applyVerifiedLocalCleanup(ctx, p.id, verifiedCleanIds, LocalCleanupManager.TRIGGER_AUTO_POST_SYNC);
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
            List<String> chunkIds = new ArrayList<>(chunk.size());
            for (Sms s : chunk) {
                seals.put(s.id, IntegritySeal.compute(p.backendProjectId, s.trx, s.method, s.amount, s.time));
                byIdemp.put(s.idempotencyKey, s);
                chunkIds.add(s.id);
            }
            Store.updateBatchForOwner(ctx, chunkIds, p.id, x -> x.markSyncingForOwner(p.id));
            try {
                JSONArray acks = Api.putProjectScopedBatchSupabase(p, chunk, seals, deviceId);
                if (Projects.isDeleted(ctx, p.id)) {
                    Store.quarantineDeletedProject(ctx, p.id);
                    return sent;
                }
                Map<String, JSONObject> acksBySmsId = new HashMap<>(acks.length());
                for (int i = 0; i < acks.length(); i++) {
                    JSONObject ack = acks.optJSONObject(i);
                    if (ack == null) continue;
                    Sms item = byIdemp.get(ack.optString("idempotencyKey", ""));
                    if (item != null) {
                        acksBySmsId.put(item.id, ack);
                    }
                }
                final int[] chunkSent = {0};
                final List<String> confirmedCleanIds = new ArrayList<>();
                Store.updateBatchForOwner(ctx, chunkIds, p.id, x -> {
                    JSONObject ack = acksBySmsId.get(x.id);
                    if (ack == null) {
                        x.markRetryRequiredForOwner(p.id, "MISSING_ACK");
                        return;
                    }
                    String status = ack.optString("status", "");
                    String serverId = ack.optString("serverId", "");
                    boolean used = ack.optBoolean("used", false);
                    if (("SYNCED".equals(status) || "DUPLICATE_SYNCED".equals(status))
                            && !serverId.trim().isEmpty()) {
                        x.markUploadedForOwner(p.id, serverId);
                        if (used) x.markUsedForOwner(p.id);
                        confirmedCleanIds.add(x.id);
                        chunkSent[0]++;
                    } else if ("SYNCED".equals(status) || "DUPLICATE_SYNCED".equals(status)) {
                        x.markRetryRequiredForOwner(p.id, "MISSING_SERVER_REF");
                    } else {
                        String err = ack.optString("error", "REJECTED");
                        if ("INVALID_RECORD".equals(err) || "FORBIDDEN_FIELD".equals(err)) {
                            x.markFailedForOwner(p.id, err);
                        } else {
                            x.markRetryRequiredForOwner(p.id, err);
                        }
                    }
                });
                if (!confirmedCleanIds.isEmpty()) {
                    Store.applyVerifiedLocalCleanup(ctx, p.id, confirmedCleanIds, LocalCleanupManager.TRIGGER_AUTO_POST_SYNC);
                }
                sent += chunkSent[0];
            } catch (HttpError he) {
                if (Projects.isDeleted(ctx, p.id)) {
                    Store.quarantineDeletedProject(ctx, p.id);
                    return sent;
                }
                boolean terminal = isNonRetryableClientError(he.code);
                Store.updateBatchForOwner(ctx, chunkIds, p.id, x -> {
                    if (terminal) x.markFailedForOwner(p.id, "HTTP_" + he.code);
                    else x.markRetryRequiredForOwner(p.id, "HTTP_" + he.code);
                });
                throw he;
            } catch (IOException ioe) {
                if (Projects.isDeleted(ctx, p.id)) {
                    Store.quarantineDeletedProject(ctx, p.id);
                    return sent;
                }
                Store.updateBatchForOwner(ctx, chunkIds, p.id, x -> x.markRetryRequiredForOwner(p.id, "BATCH_RETRY"));
                throw ioe;
            }
        }
        return sent;
    }

    private static boolean isNonRetryableClientError(int code) {
        return code == 400 || code == 404 || code == 422;
    }

    public static String errorText(Context ctx, Exception e) {
        Context loc = LocaleManager.wrap(ctx);
        if (e instanceof HttpError) {
            HttpError he = (HttpError) e;
            if (he.code == 429) {
                return he.retryAfterSeconds > 0
                        ? loc.getString(R.string.err_rate_limited_retry_fmt, Ui.count(loc, he.retryAfterSeconds))
                        : loc.getString(R.string.err_rate_limited);
            }
            return loc.getString(R.string.err_http_server_fmt, he.code);
        }
        if (e instanceof KeyDisabled) return loc.getString(R.string.err_key_disabled);
        return loc.getString(R.string.err_no_internet);
    }

    static String fmt(long ms) {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).format(new Date(ms));
    }
}
