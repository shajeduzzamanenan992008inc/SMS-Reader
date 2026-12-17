package com.omega.nexora;

import java.io.IOException;

public class HttpError extends IOException {
    public final int code;
    public final String detail;

    public HttpError(int code) {
        this(code, "");
    }

    public HttpError(int code, String detail) {
        super(detail != null && !detail.isEmpty() ? ("HTTP " + code + ": " + detail) : ("HTTP " + code));
        this.code = code;
        this.detail = detail != null ? detail : "";
    }
}
