package com.omega.nexora;

import android.content.Context;
import android.net.Uri;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;

/**
 * One website / game project configuration.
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
    public String connectionType = SupabasePoolerConfig.ConnectionType.HTTPS_GATEWAY.wireName;
    public String effectiveHttpsUrl = "";
    public String keyFingerprint = "";
    public String keyPrefix = "";
    public String activationNonce = "";
    public long activatedAt = 0L;
    public String syncStateLabel = "IDLE";

    public Project(String id, String name, String dbUrl, String key, int slot, String methods) {
        this.id = id != null ? id : "";
        this.name = name != null ? name : "";
        this.dbUrl = dbUrl != null ? dbUrl : "";
        this.key = key != null ? key : "";
        this.slot = slot;
        this.methods = methods != null ? methods : "";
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
                || (effectiveHttpsUrl != null && !effectiveHttpsUrl.trim().isEmpty());
        boolean hasCredential = (key != null && !key.trim().isEmpty())
                || (authToken != null && !authToken.trim().isEmpty()
                    && keyFingerprint != null && !keyFingerprint.trim().isEmpty());
        return hasEndpoint && hasCredential;
    }

    public boolean hasProjectScopedAuth() {
        return hasValidCredentials()
                && backendProjectId != null && !backendProjectId.trim().isEmpty()
                && authToken != null && !authToken.trim().isEmpty();
    }

    public String resolvedHttpsEndpoint() {
        if (effectiveHttpsUrl != null && !effectiveHttpsUrl.trim().isEmpty()) {
            return effectiveHttpsUrl.trim();
        }
        return dbUrl != null ? dbUrl.trim() : "";
    }

    public boolean isSupabaseBackend() {
        SupabasePoolerConfig.ConnectionType t = SupabasePoolerConfig.ConnectionType.fromWire(connectionType);
        return t == SupabasePoolerConfig.ConnectionType.SUPABASE_REST
                || t == SupabasePoolerConfig.ConnectionType.SUPABASE_TRANSACTION_POOLER
                || t == SupabasePoolerConfig.ConnectionType.SUPABASE_SESSION_POOLER
                || t == SupabasePoolerConfig.ConnectionType.SUPABASE_DIRECT_POSTGRES;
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
        return ctx != null ? ctx.getString(R.string.project_filter_fmt, sim, m) : sim + " • " + m;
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
                    .put("syncStateLabel", syncStateLabel != null ? syncStateLabel : "IDLE");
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
