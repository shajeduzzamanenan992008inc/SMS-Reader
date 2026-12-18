package com.omega.nexora;

import org.json.JSONObject;

import java.io.IOException;

public class HttpError extends IOException {
    public final int code;
    public final String detail;
    public final String serverErrorCode;
    public final int retryAfterSeconds;

    public HttpError(int code) {
        this(code, "", 0);
    }

    public HttpError(int code, String detail) {
        this(code, detail, 0);
    }

    public HttpError(int code, String detail, int retryAfterSeconds) {
        super(detail != null && !detail.isEmpty() ? ("HTTP " + code + ": " + detail) : ("HTTP " + code));
        this.code = code;
        this.detail = detail != null ? detail : "";
        this.serverErrorCode = extractErrorCode(this.detail);
        int parsedRetry = retryAfterSeconds > 0 ? retryAfterSeconds : extractRetryAfterSeconds(this.detail);
        this.retryAfterSeconds = Math.max(0, parsedRetry);
    }

    public static String extractErrorCode(String rawDetail) {
        if (rawDetail == null) return "";
        String trimmed = rawDetail.trim();
        if (!trimmed.startsWith("{")) return "";
        try {
            JSONObject obj = new JSONObject(trimmed);
            JSONObject nestedErr = obj.optJSONObject("error");
            if (nestedErr != null) {
                String nestedCode = nestedErr.optString("code", "").trim();
                if (!nestedCode.isEmpty() && !"null".equalsIgnoreCase(nestedCode)) return nestedCode;
                String nestedErrCode = nestedErr.optString("error_code", "").trim();
                if (!nestedErrCode.isEmpty() && !"null".equalsIgnoreCase(nestedErrCode)) return nestedErrCode;
            }
            Object rawErr = obj.opt("error");
            if (rawErr instanceof String) {
                String err = ((String) rawErr).trim();
                if (!err.isEmpty() && !"null".equalsIgnoreCase(err)) return err;
            }
            String codeVal = obj.optString("code", "").trim();
            if (!codeVal.isEmpty() && !"null".equalsIgnoreCase(codeVal)) return codeVal;
            String errorCode = obj.optString("error_code", "").trim();
            if (!errorCode.isEmpty() && !"null".equalsIgnoreCase(errorCode)) return errorCode;
        } catch (Exception ignored) { }
        return "";
    }

    public static int extractRetryAfterSeconds(String rawDetail) {
        if (rawDetail == null) return 0;
        String trimmed = rawDetail.trim();
        if (!trimmed.startsWith("{")) return 0;
        try {
            JSONObject obj = new JSONObject(trimmed);
            int top = obj.optInt("retry_after_seconds", 0);
            if (top > 0) return top;
            JSONObject nestedErr = obj.optJSONObject("error");
            if (nestedErr != null) {
                int errRetry = nestedErr.optInt("retry_after_seconds", 0);
                if (errRetry > 0) return errRetry;
                JSONObject details = nestedErr.optJSONObject("details");
                if (details != null) {
                    int detRetry = details.optInt("retry_after_seconds", 0);
                    if (detRetry > 0) return detRetry;
                }
            }
            JSONObject details = obj.optJSONObject("details");
            if (details != null) {
                int detRetry = details.optInt("retry_after_seconds", 0);
                if (detRetry > 0) return detRetry;
            }
        } catch (Exception ignored) { }
        return 0;
    }
}
