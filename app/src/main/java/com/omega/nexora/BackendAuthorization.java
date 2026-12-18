package com.omega.nexora;

/**
 * Evaluates whether a project holds an authenticated, project-scoped backend
 * authorization and canonical identity contract for payment synchronization.
 */
public final class BackendAuthorization {
    private BackendAuthorization() {}

    public static final String CODE_BLOCKED = "SYNC_AUTHORIZATION_BLOCKED";
    public static final String CODE_ACTIVATION_BLOCKED = "ACTIVATION_CONTRACT_BLOCKED";
    public static final String CODE_REAUTH_REQUIRED = "REAUTH_REQUIRED";
    public static final String CODE_PROJECT_DELETED = "PROJECT_DELETED";
    public static final String CODE_IDENTITY_MISMATCH = "IDENTITY_MISMATCH";
    public static final String CODE_SCHEMA_INVALID = "SCHEMA_VALIDATION_FAILED";
    public static final String CODE_INSTALLATION_REVOKED = "INSTALLATION_REVOKED";
    public static final String CODE_PERMISSION_DENIED = "PERMISSION_DENIED";
    public static final String CODE_RATE_LIMITED = "RATE_LIMITED";
    public static final String CODE_USAGE_LIMIT_REACHED = "USAGE_LIMIT_REACHED";

    private static final java.util.regex.Pattern PROJECT_ID_PATTERN =
            java.util.regex.Pattern.compile("^[A-Za-z0-9_-]{3,64}$");

    public enum AuthStatus {
        AUTHORIZED_PROJECT_SCOPED,
        SYNC_AUTHORIZATION_BLOCKED,
        REAUTH_REQUIRED,
        IDENTITY_MISMATCH
    }

    public static AuthStatus evaluate(Project p) {
        if (p == null || p.requiresReauth || !p.hasValidCredentials()) {
            return AuthStatus.REAUTH_REQUIRED;
        }
        if (!p.hasProjectScopedAuth()) {
            return AuthStatus.SYNC_AUTHORIZATION_BLOCKED;
        }
        if (p.hasCanonicalIdentityMismatch()) {
            return AuthStatus.IDENTITY_MISMATCH;
        }
        return AuthStatus.AUTHORIZED_PROJECT_SCOPED;
    }

    public static boolean canUploadSms(Project p) {
        return evaluate(p) == AuthStatus.AUTHORIZED_PROJECT_SCOPED;
    }

    public static boolean canSendPlatformHeartbeat(Project p) {
        return p != null
                && !p.requiresReauth
                && p.hasPlatformCredential()
                && isValidProjectId(p.backendProjectId);
    }

    /**
     * Schema inspection, identity re-verification, and rename reconciliation may run even when
     * the project is currently flagged IDENTITY_MISMATCH so the user can recover without deleting it.
     */
    public static boolean canVerifyOrManageSupabaseProject(Project p) {
        AuthStatus st = evaluate(p);
        return st == AuthStatus.AUTHORIZED_PROJECT_SCOPED || st == AuthStatus.IDENTITY_MISMATCH;
    }

    public static boolean isValidProjectId(String backendProjectId) {
        if (backendProjectId == null) return false;
        return PROJECT_ID_PATTERN.matcher(backendProjectId.trim()).matches();
    }

    public static boolean canActivateReader(String backendProjectId, String authToken) {
        return isValidProjectId(backendProjectId)
                && authToken != null
                && !authToken.trim().isEmpty();
    }

    public static boolean canConsumeSupabaseReaderKey(String authToken) {
        return authToken != null && !authToken.trim().isEmpty();
    }
}
