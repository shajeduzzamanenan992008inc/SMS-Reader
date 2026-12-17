package com.omega.nexora;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Persists non-sensitive project metadata in SharedPreferences and encrypts sensitive
 * credentials (dbUrl, Reader Key) separately in Android Keystore AES-256-GCM storage.
 * Fails closed (marks projects requiresReauth) if credentials cannot be decrypted.
 */
public final class Projects {
    private Projects() {}

    public interface Mut { void apply(Project p); }

    private static final String LEGACY_PREF_KEY = "projects";
    private static final String META_PREF_KEY = "projects_meta_v2";
    private static final String CREDS_FILE = "project_creds.enc";
    private static final String KEY_ALIAS = "nexora_project_creds_aes_v1";
    private static final byte[] CREDS_AAD = "nexora:project_creds:v1".getBytes(StandardCharsets.UTF_8);

    private static CryptoEngine cryptoEngine = new AndroidKeyStoreCipher(KEY_ALIAS);
    private static List<Project> cache = null;

    static void setCryptoEngineForTesting(CryptoEngine engine) {
        cryptoEngine = engine != null ? engine : new AndroidKeyStoreCipher(KEY_ALIAS);
        cache = null;
    }

    static synchronized void resetCacheForTesting() {
        cache = null;
    }

    private static synchronized List<Project> load(Context c) {
        if (cache != null) return cache;
        SharedPreferences sp = Prefs.sp(c);
        File credsFile = new File(c.getFilesDir(), CREDS_FILE);

        // One-time migration from legacy plaintext "projects" SharedPreferences JSON
        if (sp.contains(LEGACY_PREF_KEY)) {
            List<Project> migrated = migrateLegacy(c, sp, credsFile);
            if (migrated != null) {
                cache = migrated;
                return cache;
            }
        }

        List<Project> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString(META_PREF_KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                out.add(Project.fromMetadataJson(a.getJSONObject(i)));
            }
        } catch (Exception ignored) { }

        if (!out.isEmpty()) {
            applyEncryptedCredentials(credsFile, out);
        }
        cache = out;
        return out;
    }

    private static List<Project> migrateLegacy(Context c, SharedPreferences sp, File credsFile) {
        String rawLegacy = sp.getString(LEGACY_PREF_KEY, "");
        if (rawLegacy == null || rawLegacy.trim().isEmpty()) {
            sp.edit().remove(LEGACY_PREF_KEY).apply();
            return null;
        }
        List<Project> parsed = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(rawLegacy);
            for (int i = 0; i < a.length(); i++) {
                parsed.add(Project.fromLegacyJson(a.getJSONObject(i)));
            }
        } catch (Exception e) {
            return null;
        }

        if (parsed.isEmpty()) {
            sp.edit().remove(LEGACY_PREF_KEY).apply();
            return parsed;
        }

        // Encrypt credentials, write atomically, read-back verify, then strip legacy plaintext
        try {
            writeAndVerifyCredentials(credsFile, parsed);
            saveMetadataOnly(sp, parsed);
            sp.edit().remove(LEGACY_PREF_KEY).commit();
            return parsed;
        } catch (Exception e) {
            // Fail closed: do NOT guess credentials and do NOT erase user projects
            for (Project p : parsed) {
                p.dbUrl = "";
                p.key = "";
                p.requiresReauth = true;
                p.lastError = BackendAuthorization.CODE_REAUTH_REQUIRED;
            }
            return parsed;
        }
    }

    private static void applyEncryptedCredentials(File credsFile, List<Project> projects) {
        if (!credsFile.exists()) {
            File tmp = new File(credsFile.getParentFile(), CREDS_FILE + ".tmp");
            if (tmp.exists()) {
                try {
                    Map<String, String[]> recovered = readCredentials(tmp);
                    if (!recovered.isEmpty() && tmp.renameTo(credsFile)) {
                        bindCredentials(projects, recovered);
                        return;
                    }
                } catch (Exception ignored) { }
            }
            markAllReauth(projects);
            return;
        }

        try {
            Map<String, String[]> creds = readCredentials(credsFile);
            bindCredentials(projects, creds);
        } catch (Exception e) {
            // Decryption / authentication failed -> fail closed and require re-auth
            markAllReauth(projects);
        }
    }

    private static void bindCredentials(List<Project> projects, Map<String, String[]> creds) {
        for (Project p : projects) {
            String[] pair = creds.get(p.id);
            if (pair == null || pair[0].trim().isEmpty() || pair[1].trim().isEmpty()) {
                p.dbUrl = "";
                p.key = "";
                p.requiresReauth = true;
                p.lastError = BackendAuthorization.CODE_REAUTH_REQUIRED;
            } else {
                p.dbUrl = pair[0];
                p.key = pair[1];
                p.requiresReauth = false;
                if (BackendAuthorization.CODE_REAUTH_REQUIRED.equals(p.lastError)) {
                    p.lastError = "";
                }
            }
        }
    }

    private static void markAllReauth(List<Project> projects) {
        for (Project p : projects) {
            p.dbUrl = "";
            p.key = "";
            p.requiresReauth = true;
            p.lastError = BackendAuthorization.CODE_REAUTH_REQUIRED;
        }
    }

    private static Map<String, String[]> readCredentials(File file) throws IOException, GeneralSecurityException {
        byte[] encrypted = readAllBytes(file);
        byte[] plain = cryptoEngine.decrypt(encrypted, CREDS_AAD);
        try {
            JSONObject root = new JSONObject(new String(plain, StandardCharsets.UTF_8));
            Map<String, String[]> map = new HashMap<>();
            Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String pid = keys.next();
                JSONObject entry = root.getJSONObject(pid);
                map.put(pid, new String[]{entry.optString("dbUrl", ""), entry.optString("key", "")});
            }
            return map;
        } catch (Exception e) {
            throw new GeneralSecurityException("Corrupted credential payload", e);
        }
    }

    private static void writeAndVerifyCredentials(File dst, List<Project> projects) throws IOException, GeneralSecurityException {
        JSONObject root = new JSONObject();
        try {
            for (Project p : projects) {
                if (!p.requiresReauth && !p.dbUrl.isEmpty() && !p.key.isEmpty()) {
                    root.put(p.id, new JSONObject().put("dbUrl", p.dbUrl).put("key", p.key));
                }
            }
        } catch (Exception e) {
            throw new IOException("Failed to serialize credentials", e);
        }
        byte[] plain = root.toString().getBytes(StandardCharsets.UTF_8);
        byte[] enc = cryptoEngine.encrypt(plain, CREDS_AAD);

        File tmp = new File(dst.getParentFile(), CREDS_FILE + ".tmp");
        try (FileOutputStream os = new FileOutputStream(tmp)) {
            os.write(enc);
            os.getFD().sync();
        }
        if (!tmp.renameTo(dst)) {
            if (dst.exists() && !dst.delete()) {
                throw new IOException("Unable to replace credential file");
            }
            if (!tmp.renameTo(dst)) {
                throw new IOException("Atomic credential rename failed");
            }
        }

        // Read back and verify authenticated decryption
        Map<String, String[]> verified = readCredentials(dst);
        for (Project p : projects) {
            if (!p.requiresReauth && !p.dbUrl.isEmpty() && !p.key.isEmpty()) {
                String[] pair = verified.get(p.id);
                if (pair == null || !p.dbUrl.equals(pair[0]) || !p.key.equals(pair[1])) {
                    throw new GeneralSecurityException("Credential verification mismatch");
                }
            }
        }
    }

    private static void saveMetadataOnly(SharedPreferences sp, List<Project> projects) {
        JSONArray a = new JSONArray();
        for (Project p : projects) a.put(p.toMetadataJson());
        sp.edit().putString(META_PREF_KEY, a.toString()).apply();
    }

    private static void save(Context c) {
        saveMetadataOnly(Prefs.sp(c), cache);
        File credsFile = new File(c.getFilesDir(), CREDS_FILE);
        try {
            writeAndVerifyCredentials(credsFile, cache);
        } catch (Exception e) {
            markAllReauth(cache);
            saveMetadataOnly(Prefs.sp(c), cache);
        }
    }

    private static byte[] readAllBytes(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    public static synchronized List<Project> all(Context c) { return new ArrayList<>(load(c)); }
    public static synchronized boolean hasAny(Context c) { return !load(c).isEmpty(); }
    public static synchronized void add(Context c, Project p) { load(c).add(p); save(c); }

    public static synchronized void remove(Context c, String id) {
        Iterator<Project> it = load(c).iterator();
        while (it.hasNext()) if (it.next().id.equals(id)) it.remove();
        save(c);
    }

    public static synchronized void update(Context c, String id, Mut m) {
        for (Project p : load(c)) {
            if (p.id.equals(id)) { m.apply(p); save(c); return; }
        }
    }

    public static synchronized void updateCredentials(Context c, String id, String dbUrl, String key) {
        for (Project p : load(c)) {
            if (p.id.equals(id)) {
                p.dbUrl = dbUrl != null ? dbUrl : "";
                p.key = key != null ? key : "";
                p.requiresReauth = p.dbUrl.isEmpty() || p.key.isEmpty();
                p.lastError = p.requiresReauth ? BackendAuthorization.CODE_REAUTH_REQUIRED : "";
                save(c);
                return;
            }
        }
    }
}
