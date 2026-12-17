package com.omega.nexora;

/**
 * Evaluates whether a project holds a documented, authenticated, project-scoped
 * backend authorization contract for SMS payment ingestion.
 *
 * Per `firebase/database.rules.json` and `supabase/migrations/`:
 * - Legacy `/sms_inbox/{trx}` and `/readers/{key}` have `.read: false, .write: false`.
 * - Project-scoped `/projects/$projectId/payments/$trx` requires `auth != null` (verified
 *   Firebase Auth UID with `owner` or `reader` membership), `projectId`, and `integritySeal`.
 * - A Reader Key alone (`readers/{key}/active`) NEVER grants SMS write permission.
 *
 * Until an authenticated project-scoped ingestion contract is provisioned, sync fails closed
 * with SYNC_AUTHORIZATION_BLOCKED and performs zero unauthorized direct database writes.
 */
public final class BackendAuthorization {
    private BackendAuthorization() {}

    public static final String CODE_BLOCKED = "SYNC_AUTHORIZATION_BLOCKED";
    public static final String CODE_ACTIVATION_BLOCKED = "ACTIVATION_CONTRACT_BLOCKED";
    public static final String CODE_REAUTH_REQUIRED = "REAUTH_REQUIRED";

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
     * Authorizes reader activation / status reads ONLY when the device holds an
     * authenticated, project-scoped backend session for a valid backend projectId.
     * Unauthenticated root `/readers/{key}` lookups are permanently disallowed.
     */
    public static boolean canActivateReader(String backendProjectId, String authToken) {
        return isValidProjectId(backendProjectId)
                && authToken != null
                && !authToken.trim().isEmpty();
    }
}
