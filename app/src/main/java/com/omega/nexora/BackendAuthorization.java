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
    public static final String CODE_REAUTH_REQUIRED = "REAUTH_REQUIRED";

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
}
