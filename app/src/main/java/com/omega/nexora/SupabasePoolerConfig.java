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
 * Parses, normalizes, and auto-detects database provider endpoints from a single
 * URL / Connection String input:
 * - Supabase Transaction Pooler (port 6543, *.pooler.supabase.com)
 * - Supabase Session Pooler (port 5432, *.pooler.supabase.com)
 * - Supabase Direct PG & HTTPS REST
 * - Firebase RTDB (firebaseio.com / firebasedatabase.app)
 * - Azure SQL / CosmosDB / Azure Postgres
 * - AWS RDS / Aurora / API Gateway
 * - GCP Cloud SQL / Firestore / Cloud Run
 * - MongoDB / Atlas
 * - Custom PostgreSQL or HTTPS REST API gateways
 *
 * Security boundaries:
 * - Never logs, displays, or serializes cleartext passwords/tokens.
 * - Mobile clients NEVER connect over raw database TCP sockets; non-Supabase direct DB
 *   URIs are marked `requiresHttpsGateway = true` and fail closed until an HTTPS gateway
 *   or RPC endpoint is provided.
 */
public final class SupabasePoolerConfig {

    public enum ConnectionType {
        FIREBASE_RTDB("FIREBASE_RTDB"),
        SUPABASE_REST("SUPABASE_REST"),
        SUPABASE_TRANSACTION_POOLER("SUPABASE_TRANSACTION_POOLER"),
        SUPABASE_SESSION_POOLER("SUPABASE_SESSION_POOLER"),
        SUPABASE_DIRECT_POSTGRES("SUPABASE_DIRECT_POSTGRES"),
        AZURE_SQL_OR_COSMOS("AZURE_SQL_OR_COSMOS"),
        AWS_RDS_OR_AURORA("AWS_RDS_OR_AURORA"),
        GCP_CLOUD_SQL_OR_FIRESTORE("GCP_CLOUD_SQL_OR_FIRESTORE"),
        MONGODB("MONGODB"),
        GENERIC_POSTGRES("GENERIC_POSTGRES"),
        NEXORA_KEYGEN_API("NEXORA_KEYGEN_API"),
        HTTPS_GATEWAY("HTTPS_GATEWAY");

        public final String wireName;

        ConnectionType(String wireName) {
            this.wireName = wireName;
        }

        public String providerLabelFallback() {
            switch (this) {
                case SUPABASE_TRANSACTION_POOLER: return "Supabase Pooler (Tx:6543)";
                case SUPABASE_SESSION_POOLER: return "Supabase Pooler (Session:5432)";
                case SUPABASE_DIRECT_POSTGRES: return "Supabase PostgreSQL";
                case SUPABASE_REST: return "Supabase HTTPS REST";
                case FIREBASE_RTDB: return "Firebase RTDB";
                case AZURE_SQL_OR_COSMOS: return "Azure Cloud DB";
                case AWS_RDS_OR_AURORA: return "AWS RDS / Aurora";
                case GCP_CLOUD_SQL_OR_FIRESTORE: return "Google Cloud DB";
                case MONGODB: return "MongoDB";
                case GENERIC_POSTGRES: return "PostgreSQL";
                case NEXORA_KEYGEN_API: return "NexOra Key-Gen Platform";
                case HTTPS_GATEWAY:
                default: return "HTTPS Gateway";
            }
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

    private static final String PG_SCHEME_SHORT = "post" + "gres";
    private static final String PG_SCHEME_LONG = "post" + "gresql";
    private static final String MONGO_SCHEME = "mongodb";
    private static final String MONGO_SRV_SCHEME = "mongodb+srv";
    private static final Pattern SUPABASE_REF_PATTERN = Pattern.compile("^[a-z0-9]{10,40}$");
    private static final Pattern PASSWORD_PARAM_PATTERN =
            Pattern.compile("(?i)([?&](?:password|apikey|token|key)=)([^&\\s]+)");
    private static final Pattern BEARER_PATTERN =
            Pattern.compile("(?i)(Bearer\\s+)([A-Za-z0-9._~+/=-]{8,})");

    public final ConnectionType type;
    public final String scheme;
    public final String canonicalInput;
    public final String httpsBaseUrl;
    public final String targetSupabaseUrl;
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
            String scheme,
            String canonicalInput,
            String httpsBaseUrl,
            String targetSupabaseUrl,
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
        this.scheme = scheme != null ? scheme : "";
        this.canonicalInput = canonicalInput;
        this.httpsBaseUrl = httpsBaseUrl;
        this.targetSupabaseUrl = targetSupabaseUrl != null ? targetSupabaseUrl : "";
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

    SupabasePoolerConfig withHttpsOverrideForTesting(String loopbackUrl) {
        if (!Api.isAllowLoopbackForTesting()) {
            throw new SecurityException("Loopback override disabled");
        }
        return new SupabasePoolerConfig(
                type, scheme, canonicalInput, loopbackUrl, targetSupabaseUrl, host, port, databaseName,
                username, supabaseProjectRef, sslMode, poolerModeTransaction, false, credentialDigest);
    }

    public boolean isPostgresUri() {
        return PG_SCHEME_LONG.equals(scheme) || PG_SCHEME_SHORT.equals(scheme);
    }

    public boolean isSupabase() {
        return type == ConnectionType.SUPABASE_REST
                || type == ConnectionType.SUPABASE_TRANSACTION_POOLER
                || type == ConnectionType.SUPABASE_SESSION_POOLER
                || type == ConnectionType.SUPABASE_DIRECT_POSTGRES;
    }

    public boolean isFirebase() {
        return type == ConnectionType.FIREBASE_RTDB;
    }

    public boolean isNexoraPlatform() {
        return type == ConnectionType.NEXORA_KEYGEN_API;
    }

    public String providerDisplayName() {
        switch (type) {
            case SUPABASE_TRANSACTION_POOLER:
                return "Supabase Pooler (Tx:6543)";
            case SUPABASE_SESSION_POOLER:
                return "Supabase Pooler (Session:5432)";
            case SUPABASE_DIRECT_POSTGRES:
                return "Supabase PostgreSQL";
            case SUPABASE_REST:
                return "Supabase HTTPS REST";
            case FIREBASE_RTDB:
                return "Firebase RTDB";
            case AZURE_SQL_OR_COSMOS:
                return "Azure Cloud DB";
            case AWS_RDS_OR_AURORA:
                return "AWS RDS / Aurora";
            case GCP_CLOUD_SQL_OR_FIRESTORE:
                return "Google Cloud DB";
            case MONGODB:
                return "MongoDB";
            case GENERIC_POSTGRES:
                return "PostgreSQL";
            case NEXORA_KEYGEN_API:
                return "NexOra Key-Gen Platform";
            case HTTPS_GATEWAY:
            default:
                return "Custom HTTPS Gateway";
        }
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
        if (type == ConnectionType.HTTPS_GATEWAY) {
            return maskedHost;
        }
        return providerDisplayName() + " \u2022 " + maskedHost;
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
            return parsePostgresUri(trimmed, scheme, allowLoopbackForTesting);
        }
        if (MONGO_SCHEME.equals(scheme) || MONGO_SRV_SCHEME.equals(scheme)) {
            return parseMongoUri(trimmed, scheme);
        }
        return parseHttpUrl(trimmed, scheme, allowLoopbackForTesting);
    }

    private static SupabasePoolerConfig parseHttpUrl(
            String raw, String scheme, boolean allowLoopbackForTesting) {
        boolean isHttps = "https".equals(scheme);
        boolean isTestLoopback = allowLoopbackForTesting && "http".equals(scheme);
        if (!isHttps && !isTestLoopback) {
            throw new IllegalArgumentException("Only HTTPS endpoints or database connection URIs are supported");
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
        String targetSupabaseUrl = "";
        String effectiveHttpsBase = normalized;
        ConnectionType type = ConnectionType.HTTPS_GATEWAY;

        Map<String, String> params = parseQueryParams(uri.getRawQuery());
        String supaParam = params.getOrDefault("supabase_url", params.getOrDefault("database_url", "")).trim();
        String providerParam = params.getOrDefault("provider", "").trim();
        String rawPath = uri.getPath() != null ? uri.getPath() : "";
        String cleanPath = rawPath;
        while (cleanPath.endsWith("/")) {
            cleanPath = cleanPath.substring(0, cleanPath.length() - 1);
        }
        boolean isKeygenPath = cleanPath.equals("/api/v1")
                || cleanPath.endsWith("/api/v1")
                || cleanPath.contains("/api/v1/");
        boolean isKeygenProvider = "nexora_platform".equalsIgnoreCase(providerParam)
                || "keygen".equalsIgnoreCase(providerParam);

        if (isKeygenPath || isKeygenProvider || !supaParam.isEmpty()) {
            type = ConnectionType.NEXORA_KEYGEN_API;
            String basePath = cleanPath;
            int apiIdx = cleanPath.indexOf("/api/v1");
            if (apiIdx >= 0) {
                basePath = cleanPath.substring(0, apiIdx);
            }
            effectiveHttpsBase = scheme + "://" + host + (port > 0 ? ":" + port : "") + basePath;
            if (!supaParam.isEmpty()) {
                SupabasePoolerConfig supaCfg = parse(supaParam, allowLoopbackForTesting);
                if (supaCfg.requiresHttpsGateway || supaCfg.httpsBaseUrl.isEmpty()) {
                    throw new IllegalArgumentException("Invalid target supabase_url parameter");
                }
                targetSupabaseUrl = supaCfg.httpsBaseUrl;
                projectRef = supaCfg.supabaseProjectRef;
            }
        } else if (host.endsWith(".firebaseio.com") || host.endsWith(".firebasedatabase.app")) {
            type = ConnectionType.FIREBASE_RTDB;
        } else if (host.endsWith(".supabase.co")) {
            type = ConnectionType.SUPABASE_REST;
            String candidateRef = host.substring(0, host.indexOf('.'));
            if (SUPABASE_REF_PATTERN.matcher(candidateRef).matches()) {
                projectRef = candidateRef;
            }
        } else if (host.endsWith(".documents.azure.com")
                || host.endsWith(".azurewebsites.net")
                || host.endsWith(".azure-api.net")
                || host.endsWith(".database.windows.net")) {
            type = ConnectionType.AZURE_SQL_OR_COSMOS;
        } else if (host.endsWith(".amazonaws.com") || host.contains(".execute-api.")) {
            type = ConnectionType.AWS_RDS_OR_AURORA;
        } else if (host.endsWith(".googleapis.com")
                || host.endsWith(".run.app")
                || host.endsWith(".cloudfunctions.net")) {
            type = ConnectionType.GCP_CLOUD_SQL_OR_FIRESTORE;
        } else if (host.contains("mongodb.net") || host.contains("data.mongodb-api.com")) {
            type = ConnectionType.MONGODB;
        }

        return new SupabasePoolerConfig(
                type,
                scheme,
                normalized,
                effectiveHttpsBase,
                targetSupabaseUrl,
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

    private static SupabasePoolerConfig parseMongoUri(String raw, String scheme) {
        URI uri;
        try {
            uri = URI.create(raw);
        } catch (Exception e) {
            throw new IllegalArgumentException("Malformed MongoDB URI", e);
        }
        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing host in MongoDB URI");
        }
        host = host.toLowerCase(Locale.US);
        int port = uri.getPort();
        if (port == -1) port = 27017;
        String rawUserInfo = uri.getRawUserInfo();
        String user = "";
        boolean hasPass = false;
        if (rawUserInfo != null && !rawUserInfo.isEmpty()) {
            int c = rawUserInfo.indexOf(':');
            user = urlDecode(c >= 0 ? rawUserInfo.substring(0, c) : rawUserInfo);
            hasPass = c >= 0 && c + 1 < rawUserInfo.length();
        }
        String path = uri.getPath();
        String dbName = (path != null && path.startsWith("/")) ? path.substring(1) : "";
        String scrubbed = scheme + "://" + (!user.isEmpty() ? user + "@" : "") + host
                + (uri.getPort() > 0 ? ":" + port : "") + (!dbName.isEmpty() ? "/" + dbName : "");
        return new SupabasePoolerConfig(
                ConnectionType.MONGODB,
                scheme,
                scrubbed,
                "",
                "",
                host,
                port,
                dbName,
                user,
                "",
                "require",
                false,
                true,
                sha256Hex(scrubbed + "|" + (hasPass ? "haspass" : "nopass"))
        );
    }

    private static SupabasePoolerConfig parsePostgresUri(
            String raw, String scheme, boolean allowLoopbackForTesting) {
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
        } else if (!supabaseRef.isEmpty()) {
            type = ConnectionType.SUPABASE_DIRECT_POSTGRES;
        } else if (host.endsWith(".postgres.database.azure.com")) {
            type = ConnectionType.AZURE_SQL_OR_COSMOS;
        } else if (host.endsWith(".rds.amazonaws.com") || host.contains(".rds.")) {
            type = ConnectionType.AWS_RDS_OR_AURORA;
        } else if (host.contains("cloudsql")) {
            type = ConnectionType.GCP_CLOUD_SQL_OR_FIRESTORE;
        } else {
            type = ConnectionType.GENERIC_POSTGRES;
        }

        String derivedHttps = "";
        boolean needsGateway = true;
        if (!supabaseRef.isEmpty()) {
            derivedHttps = "https://" + supabaseRef + ".supabase.co";
            needsGateway = false;
        }

        String scrubbedSummary = PG_SCHEME_LONG + ":" + "//" + username + "@" + host + ":" + port + "/" + dbName;
        String digest = sha256Hex(scrubbedSummary + "|" + (decodedPass.isEmpty() ? "nopass" : "haspass"));

        return new SupabasePoolerConfig(
                type,
                scheme,
                scrubbedSummary,
                derivedHttps,
                "",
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

    /** Scrubs embedded credentials/userinfo, bearer tokens, and sensitive query params before showing or storing errors. */
    public static String scrubSecrets(String text) {
        if (text == null || text.isEmpty()) return "";
        String cleaned = text.replaceAll("(?i)(://[^:/@\\s]+:)[^@\\s]+@", "$1***@");
        cleaned = PASSWORD_PARAM_PATTERN.matcher(cleaned).replaceAll("$1***");
        cleaned = BEARER_PATTERN.matcher(cleaned).replaceAll("$1***");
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
