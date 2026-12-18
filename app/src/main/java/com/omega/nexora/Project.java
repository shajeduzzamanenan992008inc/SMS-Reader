package com.omega.nexora;

import android.content.Context;
import android.net.Uri;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;

/**
 * One Project & Reader binding configuration.
 * Sensitive credentials (dbUrl, effectiveHttpsUrl, key, authToken, backendProjectId,
 * keyFingerprint, activationNonce) are NEVER serialized in metadata JSON; they are
 * encrypted at rest separately in Projects' Android Keystore vault.
 */
public class Project {
    public final String id;
    public String name;
    public String dbUrl;
    public String key;
    public int slot;            // 0 = any SIM, 1 = SIM 1, 2 = SIM 2
    public String methods;      // "" = all, otherwise e.g. "bkash,nagad"
    public boolean active = true;
    public long lastOk = 0L;
    public String lastError = "";
    public boolean requiresReauth = false;

    // Persistent authenticated project-scoped ingestion contract (encrypted in project_creds.enc)
    public String backendProjectId = "";
    public String authToken = "";
    public String deviceCredential = "";
    public String keyPlatformUrl = "";
    public String connectionType = SupabasePoolerConfig.ConnectionType.HTTPS_GATEWAY.wireName;
    public String effectiveHttpsUrl = "";
    public String keyFingerprint = "";
    public String keyPrefix = "";
    public String activationNonce = "";
    public long activatedAt = 0L;
    public String syncStateLabel = "IDLE";

    // Canonical Project & Reader Identity + Universal Key + Schema Verification State
    public String canonicalProjectName = "";
    public String readerId = "";
    public String readerName = ""; // MUST remain empty if backend omits Reader Name; never fabricated
    public String readerKeyId = "";
    public String installationId = "";
    public String keyTypeId = "";
    public String keyTypeName = "";
    public String keyPermissions = "";
    public String keyExpiresAt = "";
    public String activationStatus = "ACTIVE";
    public String keyStatus = "UNBOUND";
    public String databaseProvider = "";
    public int schemaVersion = 0;
    public long lastValidatedAt = 0L;
    public String schemaCheckStatus = "UNVERIFIED";
    public long createdAt = 0L;
    public long updatedAt = 0L;

    public Project(String id, String name, String dbUrl, String key, int slot, String methods) {
        this.id = id != null ? id : "";
        this.name = name != null ? name : "";
        this.dbUrl = dbUrl != null ? dbUrl : "";
        this.key = key != null ? key : "";
        this.slot = slot;
        this.methods = methods != null ? methods : "";
        this.createdAt = System.currentTimeMillis();
        this.updatedAt = this.createdAt;
    }

    /**
     * Strict eligibility check:
     * - Project must be active.
     * - Method filter must match if configured.
     * - SIM-specific projects (slot 1 or 2) NEVER match unknown SIM attribution (smsSlot == 0).
     */
    public boolean accepts(String method, int smsSlot) {
        if (!active) return false;
        if (method == null || method.isEmpty()) return false;
        if (!methods.isEmpty() && !Arrays.asList(methods.split(",")).contains(method)) return false;
        if (slot != 0 && smsSlot != slot) return false;
        return true;
    }

    public boolean hasValidCredentials() {
        if (requiresReauth) return false;
        boolean hasEndpoint = (dbUrl != null && !dbUrl.trim().isEmpty())
                || (effectiveHttpsUrl != null && !effectiveHttpsUrl.trim().isEmpty())
                || (keyPlatformUrl != null && !keyPlatformUrl.trim().isEmpty());
        boolean hasCredential = (key != null && !key.trim().isEmpty())
                || (deviceCredential != null && !deviceCredential.trim().isEmpty())
                || (authToken != null && !authToken.trim().isEmpty()
                    && keyFingerprint != null && !keyFingerprint.trim().isEmpty());
        return hasEndpoint && hasCredential;
    }

    public boolean hasPlatformCredential() {
        return !requiresReauth
                && keyPlatformUrl != null && !keyPlatformUrl.trim().isEmpty()
                && deviceCredential != null && !deviceCredential.trim().isEmpty();
    }

    public boolean hasUniversalPlatformCredential() {
        return !requiresReauth
                && !hasPlatformCredential()
                && keyPlatformUrl != null && !keyPlatformUrl.trim().isEmpty()
                && key != null && !key.trim().isEmpty()
                && !"reader".equalsIgnoreCase(keyTypeId != null ? keyTypeId.trim() : "");
    }

    public boolean hasProjectScopedAuth() {
        if (!hasValidCredentials() || backendProjectId == null || backendProjectId.trim().isEmpty()) {
            return false;
        }
        boolean hasLegacyAuth = authToken != null && !authToken.trim().isEmpty();
        boolean hasPlatformAuth = deviceCredential != null && !deviceCredential.trim().isEmpty()
                && keyPlatformUrl != null && !keyPlatformUrl.trim().isEmpty();
        boolean hasUniversalAuth = hasUniversalPlatformCredential();
        return hasLegacyAuth || hasPlatformAuth || hasUniversalAuth;
    }

    public String resolvedHttpsEndpoint() {
        if (effectiveHttpsUrl != null && !effectiveHttpsUrl.trim().isEmpty()) {
            return effectiveHttpsUrl.trim();
        }
        if (keyPlatformUrl != null && !keyPlatformUrl.trim().isEmpty()) {
            return keyPlatformUrl.trim();
        }
        return dbUrl != null ? dbUrl.trim() : "";
    }

    public boolean isNexoraPlatformBackend() {
        SupabasePoolerConfig.ConnectionType t = SupabasePoolerConfig.ConnectionType.fromWire(connectionType);
        return t == SupabasePoolerConfig.ConnectionType.NEXORA_KEYGEN_API
                || (keyPlatformUrl != null && !keyPlatformUrl.trim().isEmpty());
    }

    public boolean isSupabaseBackend() {
        SupabasePoolerConfig.ConnectionType t = SupabasePoolerConfig.ConnectionType.fromWire(connectionType);
        if (t == SupabasePoolerConfig.ConnectionType.SUPABASE_REST
                || t == SupabasePoolerConfig.ConnectionType.SUPABASE_TRANSACTION_POOLER
                || t == SupabasePoolerConfig.ConnectionType.SUPABASE_SESSION_POOLER
                || t == SupabasePoolerConfig.ConnectionType.SUPABASE_DIRECT_POSTGRES) {
            return true;
        }
        if (t == SupabasePoolerConfig.ConnectionType.NEXORA_KEYGEN_API) {
            String ep = resolvedHttpsEndpoint();
            String plat = keyPlatformUrl != null ? keyPlatformUrl.trim() : "";
            if (!ep.isEmpty() && !ep.equalsIgnoreCase(plat)) {
                SupabasePoolerConfig.ConnectionType dp = SupabasePoolerConfig.ConnectionType.fromWire(databaseProvider);
                return dp == SupabasePoolerConfig.ConnectionType.SUPABASE_REST
                        || dp == SupabasePoolerConfig.ConnectionType.SUPABASE_TRANSACTION_POOLER
                        || dp == SupabasePoolerConfig.ConnectionType.SUPABASE_SESSION_POOLER
                        || dp == SupabasePoolerConfig.ConnectionType.SUPABASE_DIRECT_POSTGRES
                        || (authToken != null && !authToken.trim().isEmpty());
            }
        }
        return false;
    }

    public boolean hasKeyPermission(String perm) {
        if (perm == null || perm.trim().isEmpty()) return true;
        if (keyPermissions == null || keyPermissions.trim().isEmpty()) return true;
        String wanted = perm.trim().toLowerCase(java.util.Locale.US);
        for (String item : keyPermissions.split(",")) {
            if (wanted.equals(item.trim().toLowerCase(java.util.Locale.US))) {
                return true;
            }
        }
        return false;
    }

    public String providerLabel(Context ctx) {
        if (databaseProvider != null && !databaseProvider.trim().isEmpty()) {
            SupabasePoolerConfig.ConnectionType ct = SupabasePoolerConfig.ConnectionType.fromWire(databaseProvider);
            return ct.providerLabelFallback();
        }
        if (connectionType != null && !connectionType.trim().isEmpty()) {
            SupabasePoolerConfig.ConnectionType ct = SupabasePoolerConfig.ConnectionType.fromWire(connectionType);
            return ct.providerLabelFallback();
        }
        return ctx != null ? ctx.getString(R.string.provider_unknown) : "HTTPS Gateway";
    }

    public boolean hasCanonicalIdentityMismatch() {
        if ("REVOKED".equalsIgnoreCase(keyStatus)
                || "INACTIVE".equalsIgnoreCase(activationStatus)
                || "DELETED".equalsIgnoreCase(activationStatus)
                || "MISMATCH".equalsIgnoreCase(schemaCheckStatus)
                || "IDENTITY_MISMATCH".equalsIgnoreCase(syncStateLabel)) {
            return true;
        }
        if (canonicalProjectName != null && !canonicalProjectName.trim().isEmpty()) {
            String localName = name != null ? name.trim() : "";
            return !canonicalProjectName.trim().equals(localName);
        }
        return false;
    }

    public String maskedEndpoint() {
        return maskedEndpoint(null);
    }

    public String maskedEndpoint(Context ctx) {
        if (requiresReauth || ((dbUrl == null || dbUrl.isEmpty()) && (effectiveHttpsUrl == null || effectiveHttpsUrl.isEmpty()))) {
            return ctx != null ? ctx.getString(R.string.project_endpoint_reauth) : "Re-verification required";
        }
        String candidate = dbUrl != null && !dbUrl.isEmpty() ? dbUrl : effectiveHttpsUrl;
        try {
            SupabasePoolerConfig cfg = SupabasePoolerConfig.parse(candidate, true);
            return Ui.ltr(ctx, cfg.maskedLabel());
        } catch (Exception ignored) { }
        try {
            String host = Uri.parse(candidate).getHost();
            if (host == null || host.isEmpty()) {
                return ctx != null ? ctx.getString(R.string.project_endpoint_encrypted) : "Encrypted endpoint";
            }
            if (host.length() <= 6) return Ui.ltr(ctx, "***");
            return Ui.ltr(ctx, host.substring(0, 2) + "***" + host.substring(host.indexOf('.') >= 0 ? host.indexOf('.') : host.length() - 3));
        } catch (Exception e) {
            return ctx != null ? ctx.getString(R.string.project_endpoint_encrypted) : "Encrypted endpoint";
        }
    }

    public String filterText() {
        return filterText(null);
    }

    public String filterText(Context ctx) {
        String sim = slot == 1
                ? (ctx != null ? ctx.getString(R.string.sim_option_1) : "SIM 1")
                : slot == 2
                ? (ctx != null ? ctx.getString(R.string.sim_option_2) : "SIM 2")
                : (ctx != null ? ctx.getString(R.string.sim_any) : "Any SIM");
        String m;
        if (methods.isEmpty()) {
            m = ctx != null ? ctx.getString(R.string.methods_all) : "All methods";
        } else {
            StringBuilder sb = new StringBuilder();
            for (String s : methods.split(",")) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(Ui.methodName(s));
            }
            m = sb.toString();
        }
        return ctx != null ? ctx.getString(R.string.project_filter_fmt, sim, m) : sim + " \u2022 " + m;
    }

    /** Serializes strictly non-sensitive metadata. Never writes connection URLs, tokens, or keys. */
    public JSONObject toMetadataJson() {
        try {
            return new JSONObject()
                    .put("id", id)
                    .put("name", name)
                    .put("slot", slot)
                    .put("methods", methods)
                    .put("active", active)
                    .put("lastOk", lastOk)
                    .put("lastError", SupabasePoolerConfig.scrubSecrets(lastError))
                    .put("requiresReauth", requiresReauth)
                    .put("connectionType", connectionType != null ? connectionType : "")
                    .put("keyPrefix", keyPrefix != null ? keyPrefix : "")
                    .put("activatedAt", activatedAt)
                    .put("syncStateLabel", syncStateLabel != null ? syncStateLabel : "IDLE")
                    .put("canonicalProjectName", canonicalProjectName != null ? canonicalProjectName : "")
                    .put("readerId", readerId != null ? readerId : "")
                    .put("readerName", readerName != null ? readerName : "")
                    .put("readerKeyId", readerKeyId != null ? readerKeyId : "")
                    .put("installationId", installationId != null ? installationId : "")
                    .put("keyTypeId", keyTypeId != null ? keyTypeId : "")
                    .put("keyTypeName", keyTypeName != null ? keyTypeName : "")
                    .put("keyPermissions", keyPermissions != null ? keyPermissions : "")
                    .put("keyExpiresAt", keyExpiresAt != null ? keyExpiresAt : "")
                    .put("activationStatus", activationStatus != null ? activationStatus : "ACTIVE")
                    .put("keyStatus", keyStatus != null ? keyStatus : "UNBOUND")
                    .put("databaseProvider", databaseProvider != null ? databaseProvider : "")
                    .put("schemaVersion", schemaVersion)
                    .put("lastValidatedAt", lastValidatedAt)
                    .put("schemaCheckStatus", schemaCheckStatus != null ? schemaCheckStatus : "UNVERIFIED")
                    .put("createdAt", createdAt)
                    .put("updatedAt", updatedAt);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    public static Project fromMetadataJson(JSONObject o) throws JSONException {
        Project p = new Project(
                o.getString("id"),
                o.optString("name"),
                "",
                "",
                o.optInt("slot"),
                o.optString("methods"));
        p.active = o.optBoolean("active", true);
        p.lastOk = o.optLong("lastOk");
        p.lastError = o.optString("lastError");
        p.requiresReauth = o.optBoolean("requiresReauth", false);
        p.connectionType = o.optString("connectionType", SupabasePoolerConfig.ConnectionType.HTTPS_GATEWAY.wireName);
        p.keyPrefix = o.optString("keyPrefix", "");
        p.activatedAt = o.optLong("activatedAt", 0L);
        p.syncStateLabel = o.optString("syncStateLabel", "IDLE");
        p.canonicalProjectName = o.optString("canonicalProjectName", "");
        p.readerId = o.optString("readerId", "");
        String rn = o.optString("readerName", "");
        p.readerName = "null".equalsIgnoreCase(rn) ? "" : rn;
        p.readerKeyId = o.optString("readerKeyId", "");
        p.installationId = o.optString("installationId", "");
        p.keyTypeId = o.optString("keyTypeId", "");
        p.keyTypeName = o.optString("keyTypeName", "");
        p.keyPermissions = o.optString("keyPermissions", "");
        p.keyExpiresAt = o.optString("keyExpiresAt", "");
        p.activationStatus = o.optString("activationStatus", "ACTIVE");
        p.keyStatus = o.optString("keyStatus", "UNBOUND");
        p.databaseProvider = o.optString("databaseProvider", "");
        p.schemaVersion = o.optInt("schemaVersion", 0);
        p.lastValidatedAt = o.optLong("lastValidatedAt", 0L);
        p.schemaCheckStatus = o.optString("schemaCheckStatus", "UNVERIFIED");
        p.createdAt = o.optLong("createdAt", p.activatedAt);
        p.updatedAt = o.optLong("updatedAt", p.createdAt);
        return p;
    }

    /** Parses legacy SharedPreferences JSON strictly for one-time migration into encrypted vault. */
    public static Project fromLegacyJson(JSONObject o) throws JSONException {
        Project p = new Project(
                o.getString("id"),
                o.optString("name"),
                o.optString("dbUrl", ""),
                o.optString("key", ""),
                o.optInt("slot"),
                o.optString("methods"));
        p.active = o.optBoolean("active", true);
        p.lastOk = o.optLong("lastOk");
        p.lastError = o.optString("lastError");
        p.backendProjectId = o.optString("backendProjectId", "");
        p.authToken = o.optString("authToken", "");
        p.effectiveHttpsUrl = o.optString("effectiveHttpsUrl", "");
        p.connectionType = o.optString("connectionType", SupabasePoolerConfig.ConnectionType.HTTPS_GATEWAY.wireName);
        return p;
    }
}
