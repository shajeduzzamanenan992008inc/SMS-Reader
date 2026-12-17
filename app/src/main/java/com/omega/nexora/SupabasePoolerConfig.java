package com.omega.nexora;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Parses, normalizes, and validates project connection endpoints:
 * - Firebase RTDB URLs (https://*.firebaseio.com, https://*.firebasedatabase.app)
 * - Supabase HTTPS REST/RPC URLs (https://<ref>.supabase.co)
 * - Supabase Transaction Pooler (port 6543, *.pooler.supabase.com)
 * - Supabase Session Pooler (port 5432, *.pooler.supabase.com)
 * - Direct Supabase / PostgreSQL URIs (never used over raw client JDBC; routed via HTTPS gateway)
 * - Custom HTTPS API gateway endpoints
 *
 * Security boundaries:
 * - Never logs, displays, or serializes cleartext passwords in UI or diagnostics.
 * - Direct Postgres socket connections from mobile are prohibited; Pooler configs extract
 *   safe topology metadata + derived Supabase HTTPS gateway URL (or require explicit HTTPS gateway).
 */
public final class SupabasePoolerConfig {

    public enum ConnectionType {
        FIREBASE_RTDB("FIREBASE_RTDB"),
        SUPABASE_REST("SUPABASE_REST"),
        SUPABASE_TRANSACTION_POOLER("SUPABASE_TRANSACTION_POOLER"),
        SUPABASE_SESSION_POOLER("SUPABASE_SESSION_POOLER"),
        SUPABASE_DIRECT_POSTGRES("SUPABASE_DIRECT_POSTGRES"),
        HTTPS_GATEWAY("HTTPS_GATEWAY");

        public final String wireName;

        ConnectionType(String wireName) {
            this.wireName = wireName;
        }

        public static ConnectionType fromWire(String raw) {
            if (raw != null) {
                for (ConnectionType t : values()) {
                    if (t.wireName.equalsIgnoreCase(raw.trim())) return t;
                }
            }
            return HTTPS_GATEWAY;
        }
    }

    private static final String PG_SCHEME_SHORT = "postgres";
    private static final String PG_SCHEME_LONG = "postgresql";
    private static final Pattern SUPABASE_REF_PATTERN = Pattern.compile("^[a-z0-9]{10,40}$");
    private static final Pattern PASSWORD_PARAM_PATTERN =
            Pattern.compile("(?i)([?&](?:password|apikey|token|key)=)([^&\\s]+)");

    public final ConnectionType type;
    public final String canonicalInput;
    public final String httpsBaseUrl;
    public final String host;
    public final int port;
    public final String databaseName;
    public final String username;
    public final String supabaseProjectRef;
    public final String sslMode;
    public final boolean poolerModeTransaction;
    public final boolean requiresHttpsGateway;
    public final String credentialDigest;

    private SupabasePoolerConfig(
            ConnectionType type,
            String canonicalInput,
            String httpsBaseUrl,
            String host,
            int port,
            String databaseName,
            String username,
            String supabaseProjectRef,
            String sslMode,
            boolean poolerModeTransaction,
            boolean requiresHttpsGateway,
            String credentialDigest) {
        this.type = type;
        this.canonicalInput = canonicalInput;
        this.httpsBaseUrl = httpsBaseUrl;
        this.host = host;
        this.port = port;
        this.databaseName = databaseName;
        this.username = username;
        this.supabaseProjectRef = supabaseProjectRef;
        this.sslMode = sslMode;
        this.poolerModeTransaction = poolerModeTransaction;
        this.requiresHttpsGateway = requiresHttpsGateway;
        this.credentialDigest = credentialDigest;
    }

    public boolean isPostgresUri() {
        return type == ConnectionType.SUPABASE_TRANSACTION_POOLER
                || type == ConnectionType.SUPABASE_SESSION_POOLER
                || type == ConnectionType.SUPABASE_DIRECT_POSTGRES;
    }

    public boolean isSupabase() {
        return type == ConnectionType.SUPABASE_REST
                || type == ConnectionType.SUPABASE_TRANSACTION_POOLER
                || type == ConnectionType.SUPABASE_SESSION_POOLER
                || type == ConnectionType.SUPABASE_DIRECT_POSTGRES;
    }

    /** Returns masked human-readable label never exposing password, full host, or tokens. */
    public String maskedLabel() {
        if (host == null || host.isEmpty()) return "***";
        String maskedHost;
        int dot = host.indexOf('.');
        if (host.length() <= 6) {
            maskedHost = "***";
        } else if (dot > 2) {
            maskedHost = host.substring(0, 2) + "***" + host.substring(dot);
        } else {
            maskedHost = host.substring(0, 2) + "***" + host.substring(host.length() - 3);
        }
        if (type == ConnectionType.SUPABASE_TRANSACTION_POOLER) {
            return "Supabase Pooler (Tx:6543) • " + maskedHost;
        }
        if (type == ConnectionType.SUPABASE_SESSION_POOLER) {
            return "Supabase Pooler (Session:5432) • " + maskedHost;
        }
        if (type == ConnectionType.SUPABASE_DIRECT_POSTGRES) {
            return "PostgreSQL • " + maskedHost;
        }
        if (type == ConnectionType.SUPABASE_REST) {
            return "Supabase HTTPS • " + maskedHost;
        }
        return maskedHost;
    }

    public static SupabasePoolerConfig parse(String rawInput, boolean allowLoopbackForTesting) {
        if (rawInput == null) {
            throw new IllegalArgumentException("Connection string must not be null");
        }
        String trimmed = rawInput.trim();
        if (trimmed.isEmpty() || containsWhitespaceOrControl(trimmed)) {
            throw new IllegalArgumentException("Connection string must not contain spaces or control characters");
        }

        int schemeIdx = trimmed.indexOf("://");
        if (schemeIdx <= 0) {
            throw new IllegalArgumentException("Missing URL/URI scheme");
        }
        String scheme = trimmed.substring(0, schemeIdx).toLowerCase(Locale.US);
        if (PG_SCHEME_LONG.equals(scheme) || PG_SCHEME_SHORT.equals(scheme)) {
            return parsePostgresUri(trimmed, allowLoopbackForTesting);
        }
        return parseHttpUrl(trimmed, scheme, allowLoopbackForTesting);
    }

    private static SupabasePoolerConfig parseHttpUrl(
            String raw, String scheme, boolean allowLoopbackForTesting) {
        boolean isHttps = "https".equals(scheme);
        boolean isTestLoopback = allowLoopbackForTesting && "http".equals(scheme);
        if (!isHttps && !isTestLoopback) {
            throw new IllegalArgumentException("Only HTTPS endpoints or PostgreSQL Pooler URIs are supported");
        }

        String normalized = raw;
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.endsWith(".json")) {
            normalized = normalized.substring(0, normalized.length() - 5);
            while (normalized.endsWith("/")) {
                normalized = normalized.substring(0, normalized.length() - 1);
            }
        }

        URI uri;
        try {
            uri = URI.create(normalized);
        } catch (Exception e) {
            throw new IllegalArgumentException("Malformed HTTP(S) URL", e);
        }
        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing hostname in URL");
        }
        host = host.toLowerCase(Locale.US);
        if (isTestLoopback && !"127.0.0.1".equals(host) && !"localhost".equals(host)) {
            throw new IllegalArgumentException("HTTP allowed only for loopback in tests");
        }
        if (uri.getRawUserInfo() != null && !uri.getRawUserInfo().isEmpty()) {
            throw new IllegalArgumentException("Embedded credentials in HTTP URL userinfo are forbidden");
        }
        int port = uri.getPort();
        if (port == 0 || port > 65535 || port < -1) {
            throw new IllegalArgumentException("Invalid TCP port");
        }
        int effectivePort = port > 0 ? port : (isHttps ? 443 : 80);

        String projectRef = "";
        ConnectionType type = ConnectionType.HTTPS_GATEWAY;
        if (host.endsWith(".firebaseio.com") || host.endsWith(".firebasedatabase.app")) {
            type = ConnectionType.FIREBASE_RTDB;
        } else if (host.endsWith(".supabase.co")) {
            type = ConnectionType.SUPABASE_REST;
            String candidateRef = host.substring(0, host.indexOf('.'));
            if (SUPABASE_REF_PATTERN.matcher(candidateRef).matches()) {
                projectRef = candidateRef;
            }
        }

        return new SupabasePoolerConfig(
                type,
                normalized,
                normalized,
                host,
                effectivePort,
                "",
                "",
                projectRef,
                isHttps ? "require" : "disable",
                false,
                false,
                sha256Hex(normalized)
        );
    }

    private static SupabasePoolerConfig parsePostgresUri(
            String raw, boolean allowLoopbackForTesting) {
        URI uri;
        try {
            uri = URI.create(raw);
        } catch (Exception e) {
            throw new IllegalArgumentException("Malformed PostgreSQL Pooler URI", e);
        }
        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing host in PostgreSQL connection string");
        }
        host = host.toLowerCase(Locale.US);

        int port = uri.getPort();
        if (port == -1) port = 5432;
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Invalid PostgreSQL port: " + port);
        }

        String rawUserInfo = uri.getRawUserInfo();
        if (rawUserInfo == null || rawUserInfo.isEmpty()) {
            throw new IllegalArgumentException("Missing username in PostgreSQL connection string");
        }
        int colonIdx = rawUserInfo.indexOf(':');
        String encodedUser = colonIdx >= 0 ? rawUserInfo.substring(0, colonIdx) : rawUserInfo;
        String encodedPass = colonIdx >= 0 ? rawUserInfo.substring(colonIdx + 1) : "";
        String username = urlDecode(encodedUser);
        if (username.trim().isEmpty()) {
            throw new IllegalArgumentException("Empty PostgreSQL username");
        }
        // Decode password only to verify valid percent-encoding & hash digest; NEVER persist or return it
        String decodedPass = encodedPass.isEmpty() ? "" : urlDecode(encodedPass);

        String path = uri.getPath();
        String dbName = (path != null && path.startsWith("/")) ? path.substring(1) : (path != null ? path : "");
        if (dbName.trim().isEmpty() || dbName.contains("/")) {
            throw new IllegalArgumentException("Invalid or missing PostgreSQL database name");
        }

        Map<String, String> params = parseQueryParams(uri.getRawQuery());
        String sslMode = params.getOrDefault("sslmode", "require").toLowerCase(Locale.US);
        boolean isLoopback = allowLoopbackForTesting && ("127.0.0.1".equals(host) || "localhost".equals(host));
        if (!isLoopback && "disable".equals(sslMode)) {
            throw new IllegalArgumentException("Insecure sslmode=disable rejected for remote PostgreSQL hosts");
        }

        String supabaseRef = extractSupabaseRef(host, username);
        boolean isSupabasePoolerHost = host.endsWith(".pooler.supabase.com");
        boolean isPgBouncerParam = "true".equalsIgnoreCase(params.get("pgbouncer"));
        ConnectionType type;
        boolean txPooler = false;
        if (isSupabasePoolerHost && (port == 6543 || isPgBouncerParam)) {
            type = ConnectionType.SUPABASE_TRANSACTION_POOLER;
            txPooler = true;
        } else if (isSupabasePoolerHost) {
            type = ConnectionType.SUPABASE_SESSION_POOLER;
        } else {
            type = ConnectionType.SUPABASE_DIRECT_POSTGRES;
        }

        String derivedHttps = "";
        boolean needsGateway = true;
        if (!supabaseRef.isEmpty()) {
            derivedHttps = "https://" + supabaseRef + ".supabase.co";
            needsGateway = false;
        }

        // Canonical scrubbed summary (never includes cleartext password)
        String scrubbedSummary = PG_SCHEME_LONG + ":" + "//" + username + "@" + host + ":" + port + "/" + dbName;
        String digest = sha256Hex(scrubbedSummary + "|" + (decodedPass.isEmpty() ? "nopass" : "haspass"));

        return new SupabasePoolerConfig(
                type,
                scrubbedSummary,
                derivedHttps,
                host,
                port,
                dbName,
                username,
                supabaseRef,
                sslMode,
                txPooler,
                needsGateway,
                digest
        );
    }

    private static String extractSupabaseRef(String host, String username) {
        if (username != null) {
            int dotIdx = username.indexOf('.');
            if (dotIdx > 0 && dotIdx + 1 < username.length()) {
                String candidate = username.substring(dotIdx + 1).trim().toLowerCase(Locale.US);
                if (SUPABASE_REF_PATTERN.matcher(candidate).matches()) {
                    return candidate;
                }
            }
        }
        if (host != null && host.startsWith("db.") && host.endsWith(".supabase.co")) {
            String withoutPrefix = host.substring(3);
            int dotIdx = withoutPrefix.indexOf('.');
            if (dotIdx > 0) {
                String candidate = withoutPrefix.substring(0, dotIdx).toLowerCase(Locale.US);
                if (SUPABASE_REF_PATTERN.matcher(candidate).matches()) {
                    return candidate;
                }
            }
        }
        return "";
    }

    private static Map<String, String> parseQueryParams(String rawQuery) {
        if (rawQuery == null || rawQuery.trim().isEmpty()) return Collections.emptyMap();
        Map<String, String> map = new LinkedHashMap<>();
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            String k = urlDecode(eq >= 0 ? pair.substring(0, eq) : pair);
            String v = eq >= 0 ? urlDecode(pair.substring(eq + 1)) : "";
            if (!k.isEmpty()) map.put(k, v);
        }
        return map;
    }

    private static String urlDecode(String s) {
        try {
            return URLDecoder.decode(s, StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            throw new IllegalArgumentException("Malformed URL-encoded component", e);
        }
    }

    private static boolean containsWhitespaceOrControl(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c <= ' ' || Character.isWhitespace(c)) return true;
        }
        return false;
    }

    /** Scrubs embedded credentials/userinfo and sensitive query params before showing or storing errors. */
    public static String scrubSecrets(String text) {
        if (text == null || text.isEmpty()) return "";
        String cleaned = text.replaceAll("(?i)(://[^:/@\\s]+:)[^@\\s]+@", "$1***@");
        cleaned = PASSWORD_PARAM_PATTERN.matcher(cleaned).replaceAll("$1***");
        return cleaned;
    }

    static String sha256Hex(String value) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest((value != null ? value : "").getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format(Locale.US, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
