package com.omega.nexora;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Plain REST calls to any Firebase Realtime Database. No Firebase SDK needed. */
public final class Api {
    private Api() {}

    private static HttpURLConnection open(String db, String path, String method) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(db + "/" + path + ".json").openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        return c;
    }

    /** GET a node. Returns raw JSON text ("null" if the node does not exist). */
    public static String get(String db, String path) throws IOException {
        HttpURLConnection c = open(db, path, "GET");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new HttpError(code);
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            return sb.toString().trim();
        } finally {
            c.disconnect();
        }
    }

    public static boolean isReaderActive(String db, String key) throws IOException {
        return "true".equals(get(db, "readers/" + key + "/active"));
    }

    private static void write(HttpURLConnection c, String json) throws IOException {
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        try (OutputStream os = c.getOutputStream()) {
            os.write(json.getBytes("UTF-8"));
        }
    }

    /** Write only if the node does not exist yet (atomic, via Firebase ETag "null_etag"). */
    public static void putIfAbsent(String db, String path, String json) throws IOException {
        HttpURLConnection c = open(db, path, "PUT");
        try {
            c.setRequestProperty("if-match", "null_etag");
            write(c, json);
            int code = c.getResponseCode();
            if (code != 200 && code != 412) throw new HttpError(code);   // 412 = already exists
        } finally {
            c.disconnect();
        }
    }

    public static void put(String db, String path, String json) throws IOException {
        HttpURLConnection c = open(db, path, "PUT");
        try {
            write(c, json);
            int code = c.getResponseCode();
            if (code != 200) throw new HttpError(code);
        } finally {
            c.disconnect();
        }
    }
}
