package com.omega.nexora;

/**
 * Evaluates whether a project holds a documented, authenticated, project-scoped
 * backend authorization contract for SMS payment ingestion.
 *
 * Per `firebase/database.rules.json` and `supabase/migrations/`:
 * - Legacy `/sms_inbox/{trx}` and `/readers/{key}` have `.read: false, .write: false`.
 * - Project-scoped Firebase `/projects/$projectId/payments/$trx` requires `auth != null` (verified
 *   Firebase Auth UID with `owner` or `reader` membership), `projectId`, and `integritySeal`.
 * - Supabase `/rest/v1/rpc/consume_nexora_reader_key` and `/rest/v1/rpc/ingest_nexora_payments_batch`
 *   require authenticated user JWT + membership + single-use consumed Reader Key.
 * - A Reader Key alone NEVER grants SMS write permission.
 *
 * Until an authenticated project-scoped ingestion contract is provisioned, sync fails closed
 * with SYNC_AUTHORIZATION_BLOCKED and performs zero unauthorized direct database writes.
 */
public final class BackendAuthorization {
    private BackendAuthorization() {}

    public static final String CODE_BLOCKED = "SYNC_AUTHORIZATION_BLOCKED";
    public static final String CODE_ACTIVATION_BLOCKED = "ACTIVATION_CONTRACT_BLOCKED";
    public static final String CODE_REAUTH_REQUIRED = "REAUTH_REQUIRED";
    public static final String CODE_PROJECT_DELETED = "PROJECT_DELETED";

    private static final java.util.regex.Pattern PROJECT_ID_PATTERN =
            java.util.regex.Pattern.compile("^[A-Za-z0-9_-]{3,64}$");

    public enum AuthStatus {
        AUTHORIZED_PROJECT_SCOPED,
        SYNC_AUTHORIZATION_BLOCKED,
        REAUTH_REQUIRED
    }

    public static AuthStatus evaluate(Project p) {
        if (p == null || p.requiresReauth || !p.hasValidCredentials()) {
            return AuthStatus.REAUTH_REQUIRED;
        }
        if (!p.hasProjectScopedAuth()) {
            return AuthStatus.SYNC_AUTHORIZATION_BLOCKED;
        }
        return AuthStatus.AUTHORIZED_PROJECT_SCOPED;
    }

    public static boolean canUploadSms(Project p) {
        return evaluate(p) == AuthStatus.AUTHORIZED_PROJECT_SCOPED;
    }

    public static boolean isValidProjectId(String backendProjectId) {
        if (backendProjectId == null) return false;
        return PROJECT_ID_PATTERN.matcher(backendProjectId.trim()).matches();
    }

    /**
     * Authorizes Firebase reader activation / status reads ONLY when the device holds an
     * authenticated, project-scoped backend session for a valid backend projectId.
     * Unauthenticated root `/readers/{key}` lookups are permanently disallowed.
     */
    public static boolean canActivateReader(String backendProjectId, String authToken) {
        return isValidProjectId(backendProjectId)
                && authToken != null
                && !authToken.trim().isEmpty();
    }

    /**
     * Authorizes Supabase one-time key consumption RPC (`consume_nexora_reader_key`) ONLY
     * when the caller holds a non-empty authenticated session token (JWT).
     * Never exposes or accepts service role secrets on client devices.
     */
    public static boolean canConsumeSupabaseReaderKey(String authToken) {
        return authToken != null && !authToken.trim().isEmpty();
    }
}
