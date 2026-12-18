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
        this.retryAfterSeconds = Math.max(0, retryAfterSeconds);
    }

    public static String extractErrorCode(String rawDetail) {
        if (rawDetail == null) return "";
        String trimmed = rawDetail.trim();
        if (!trimmed.startsWith("{")) return "";
        try {
            JSONObject obj = new JSONObject(trimmed);
            String err = obj.optString("error", "").trim();
            if (!err.isEmpty() && !"null".equalsIgnoreCase(err)) return err;
            String codeVal = obj.optString("code", "").trim();
            if (!codeVal.isEmpty() && !"null".equalsIgnoreCase(codeVal)) return codeVal;
            String errorCode = obj.optString("error_code", "").trim();
            if (!errorCode.isEmpty() && !"null".equalsIgnoreCase(errorCode)) return errorCode;
        } catch (Exception ignored) { }
        return "";
    }
}
