package com.omega.nexora;

import android.content.Context;

import org.json.JSONArray;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.List;

/**
 * Encrypted-at-rest local history of captured SMS (newest first), protected with
 * Android Keystore AES-256-GCM authenticated encryption.
 *
 * Legacy plaintext `sms_store.json` is migrated atomically to `sms_store.enc`,
 * read-back verified, and removed best-effort only after verification succeeds.
 */
public final class Store {
    private Store() {}

    public interface Mut { void apply(Sms s); }

    private static final String LEGACY_FILE = "sms_store.json";
    private static final String ENC_FILE = "sms_store.enc";
    private static final String KEY_ALIAS = "nexora_sms_store_aes_v1";
    private static final byte[] STORE_AAD = "nexora:sms_store:v2".getBytes(StandardCharsets.UTF_8);
    private static final int MAX = 500;

    private static CryptoEngine cryptoEngine = new AndroidKeyStoreCipher(KEY_ALIAS);
    private static List<Sms> list = null;
    private static boolean integrityFailed = false;

    static void setCryptoEngineForTesting(CryptoEngine engine) {
        cryptoEngine = engine != null ? engine : new AndroidKeyStoreCipher(KEY_ALIAS);
        list = null;
        integrityFailed = false;
    }

    static synchronized void resetCacheForTesting() {
        list = null;
        integrityFailed = false;
    }

    public static synchronized boolean isIntegrityFailed() {
        return integrityFailed;
    }

    private static synchronized List<Sms> load(Context c) {
        if (list != null) return list;

        File filesDir = c.getFilesDir();
        File enc = new File(filesDir, ENC_FILE);
        File encTmp = new File(filesDir, ENC_FILE + ".tmp");
        File legacy = new File(filesDir, LEGACY_FILE);
        File legacyTmp = new File(filesDir, LEGACY_FILE + ".tmp");

        // 1. If encrypted store exists, authenticate and decrypt it (never fall back to plaintext)
        if (enc.exists()) {
            try {
                List<Sms> decrypted = readEncrypted(enc);
                integrityFailed = false;
                if (legacy.exists()) legacy.delete();
                if (legacyTmp.exists()) legacyTmp.delete();
                list = decrypted;
                return list;
            } catch (Exception e) {
                // Fail closed on tampering or Keystore corruption
                integrityFailed = true;
                list = new ArrayList<>();
                return list;
            }
        }

        // 2. Crash recovery: if enc is absent but enc.tmp exists and authenticates, promote it
        if (encTmp.exists() && !legacy.exists()) {
            try {
                List<Sms> recovered = readEncrypted(encTmp);
                if (encTmp.renameTo(enc)) {
                    integrityFailed = false;
                    list = recovered;
                    return list;
                }
            } catch (Exception e) {
                integrityFailed = true;
                list = new ArrayList<>();
                return list;
            }
        }

        // 3. Legacy plaintext sms_store.json migration
        if (legacy.exists()) {
            try {
                List<Sms> migrated = readAndValidateLegacy(legacy);
                writeEncryptedAndVerify(enc, migrated);
                // Best-effort deletion ONLY after verified encrypted read-back.
                // Note: flash storage controllers may retain stale blocks until wear-leveled.
                legacy.delete();
                if (legacyTmp.exists()) legacyTmp.delete();
                integrityFailed = false;
                list = migrated;
                return list;
            } catch (Exception e) {
                // Do NOT discard user data or delete legacy file; fail closed against uploads
                integrityFailed = true;
                list = new ArrayList<>();
                return list;
            }
        }

        integrityFailed = false;
        list = new ArrayList<>();
        return list;
    }

    private static List<Sms> readAndValidateLegacy(File legacy) throws Exception {
        byte[] raw = readAllBytes(legacy);
        JSONArray a = new JSONArray(new String(raw, StandardCharsets.UTF_8));
        List<Sms> out = new ArrayList<>(a.length());
        for (int i = 0; i < a.length(); i++) {
            out.add(Sms.fromJson(a.getJSONObject(i)));
        }
        return out;
    }

    private static List<Sms> readEncrypted(File file) throws IOException, GeneralSecurityException {
        byte[] envelope = readAllBytes(file);
        byte[] plain = cryptoEngine.decrypt(envelope, STORE_AAD);
        try {
            JSONArray a = new JSONArray(new String(plain, StandardCharsets.UTF_8));
            List<Sms> out = new ArrayList<>(a.length());
            for (int i = 0; i < a.length(); i++) {
                out.add(Sms.fromJson(a.getJSONObject(i)));
            }
            return out;
        } catch (Exception e) {
            throw new GeneralSecurityException("Corrupted encrypted store JSON", e);
        }
    }

    private static void writeEncryptedAndVerify(File dst, List<Sms> records) throws IOException, GeneralSecurityException {
        JSONArray a = new JSONArray();
        for (Sms s : records) a.put(s.toJson());
        byte[] plain = a.toString().getBytes(StandardCharsets.UTF_8);
        byte[] enc = cryptoEngine.encrypt(plain, STORE_AAD);

        File tmp = new File(dst.getParentFile(), ENC_FILE + ".tmp");
        try (FileOutputStream os = new FileOutputStream(tmp)) {
            os.write(enc);
            os.getFD().sync();
        }
        if (!tmp.renameTo(dst)) {
            if (dst.exists() && !dst.delete()) {
                throw new IOException("Unable to replace encrypted store");
            }
            if (!tmp.renameTo(dst)) {
                throw new IOException("Atomic encrypted store rename failed");
            }
        }

        // Read-back verification
        List<Sms> readBack = readEncrypted(dst);
        if (readBack.size() != records.size()) {
            throw new GeneralSecurityException("Encrypted store read-back count mismatch");
        }
        for (int i = 0; i < records.size(); i++) {
            if (!records.get(i).id.equals(readBack.get(i).id)) {
                throw new GeneralSecurityException("Encrypted store read-back ID mismatch");
            }
        }
    }

    private static void save(Context c) {
        if (integrityFailed) return;
        File dst = new File(c.getFilesDir(), ENC_FILE);
        try {
            writeEncryptedAndVerify(dst, list);
        } catch (Exception e) {
            integrityFailed = true;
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

    public static synchronized List<Sms> all(Context c) { return new ArrayList<>(load(c)); }

    /** false if a payment with the same TrxID is already stored or integrity check failed. */
    public static synchronized boolean add(Context c, Sms s) {
        List<Sms> l = load(c);
        if (integrityFailed) return false;
        if (!s.trx.isEmpty()) {
            for (Sms x : l) if (x.trx.equals(s.trx)) return false;
        } else {
            for (Sms x : l) if (x.trx.isEmpty() && x.address.equals(s.address) && x.body.equals(s.body)
                    && Math.abs(x.time - s.time) < 120000L) return false;
        }
        l.add(0, s);
        while (l.size() > MAX) l.remove(l.size() - 1);
        save(c);
        return !integrityFailed;
    }

    public static synchronized void update(Context c, String id, Mut m) {
        List<Sms> l = load(c);
        if (integrityFailed) return;
        for (Sms s : l) {
            if (s.id.equals(id)) { m.apply(s); save(c); return; }
        }
    }

    /** Project-scoped update: fails closed with SecurityException if caller project does not own the SMS. */
    public static synchronized void updateForOwner(Context c, String id, String projectId, Mut m) {
        List<Sms> l = load(c);
        if (integrityFailed) return;
        for (Sms s : l) {
            if (s.id.equals(id)) {
                if (!s.isAssignedTo(projectId)) {
                    throw new SecurityException("Cross-project SMS mutation denied");
                }
                m.apply(s);
                save(c);
                return;
            }
        }
    }

    /** Project-scoped delete: fails closed with SecurityException if caller project does not own the SMS. */
    public static synchronized boolean deleteForOwner(Context c, String id, String projectId) {
        List<Sms> l = load(c);
        if (integrityFailed) return false;
        for (int i = 0; i < l.size(); i++) {
            Sms s = l.get(i);
            if (s.id.equals(id)) {
                if (!s.isAssignedTo(projectId)) {
                    throw new SecurityException("Cross-project SMS deletion denied");
                }
                l.remove(i);
                save(c);
                return true;
            }
        }
        return false;
    }

    public static synchronized void clear(Context c) {
        load(c);
        if (integrityFailed) return;
        list.clear();
        save(c);
    }
}
