package com.omega.nexora;

import org.json.JSONObject;

import java.io.IOException;
import java.util.regex.Pattern;

/**
 * Project-scoped Firebase reader activation verifier.
 *
 * Contract per `firebase/database.rules.json`:
 * - Legacy root `/readers/{key}` has `.read: false, .write: false`.
 * - Authoritative reader records live at `/projects/$projectId/readers/$readerKey` and
 *   require `auth != null && root.child('projects').child($projectId).child('members').child(auth.uid).exists()`.
 * - Never permits client-fabricated `projectId`, unauthenticated fallback, or silent bypass.
 */
public final class ReaderActivation {
    private ReaderActivation() {}

    public static final String CODE_ACTIVATION_BLOCKED = BackendAuthorization.CODE_ACTIVATION_BLOCKED;
    public static final String CODE_INVALID_KEY_FORMAT = "INVALID_READER_KEY_FORMAT";

    private static final Pattern READER_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{4,64}$");

    public enum Status {
        ACTIVATED,
        KEY_NOT_FOUND,
        KEY_DISABLED,
        INVALID_ENDPOINT,
        INVALID_KEY_FORMAT,
        ACTIVATION_CONTRACT_BLOCKED,
        NETWORK_ERROR
    }

    public static final class Result {
        public final Status status;
        public final int httpCode;
        public final String errorCode;
        public final IOException ioError;

        private Result(Status status, int httpCode, String errorCode, IOException ioError) {
            this.status = status;
            this.httpCode = httpCode;
            this.errorCode = errorCode;
            this.ioError = ioError;
        }

        public boolean isActivated() {
            return status == Status.ACTIVATED;
        }

        static Result ok() {
            return new Result(Status.ACTIVATED, 200, "", null);
        }

        static Result fail(Status status, int httpCode, String errorCode, IOException ioError) {
            return new Result(status, httpCode, errorCode != null ? errorCode : "", ioError);
        }
    }

    public static boolean isValidReaderKey(String key) {
        if (key == null) return false;
        return READER_KEY_PATTERN.matcher(key.trim()).matches();
    }

    /**
     * Verifies reader activation strictly against `/projects/{backendProjectId}/readers/{readerKey}`.
     * Fails closed with ACTIVATION_CONTRACT_BLOCKED before any network request when the
     * authenticated project-scoped backend contract is absent.
     */
    public static Result verify(String dbUrl, String rawKey, String backendProjectId, String authToken) {
        final String validatedUrl;
        try {
            validatedUrl = Api.validateEndpoint(dbUrl);
        } catch (IOException e) {
            return Result.fail(Status.INVALID_ENDPOINT, 0, "INVALID_ENDPOINT", e);
        }

        String key = rawKey != null ? rawKey.trim() : "";
        if (!isValidReaderKey(key)) {
            return Result.fail(Status.INVALID_KEY_FORMAT, 0, CODE_INVALID_KEY_FORMAT, null);
        }

        if (!BackendAuthorization.canActivateReader(backendProjectId, authToken)) {
            return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 0, CODE_ACTIVATION_BLOCKED, null);
        }

        String pid = backendProjectId.trim();
        String token = authToken.trim();
        String path = "projects/" + pid + "/readers/" + key;
        try {
            String raw = Api.get(validatedUrl, path, token);
            if ("null".equals(raw)) {
                return Result.fail(Status.KEY_NOT_FOUND, 200, "KEY_NOT_FOUND", null);
            }
            JSONObject obj = new JSONObject(raw);
            if (!obj.optBoolean("active", false)) {
                return Result.fail(Status.KEY_DISABLED, 200, "KEY_DISABLED", null);
            }
            return Result.ok();
        } catch (HttpError he) {
            if (he.code == 401 || he.code == 403) {
                return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, he.code, CODE_ACTIVATION_BLOCKED, he);
            }
            return Result.fail(Status.NETWORK_ERROR, he.code, "HTTP_" + he.code, he);
        } catch (IOException ioe) {
            return Result.fail(Status.NETWORK_ERROR, 0, "NETWORK_ERROR", ioe);
        } catch (Exception e) {
            return Result.fail(Status.NETWORK_ERROR, 0, "VERIFICATION_FAILED", null);
        }
    }
}
