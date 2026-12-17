package com.omega.nexora;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Android Keystore-backed AES-256-GCM authenticated encryption.
 * Keys are generated inside AndroidKeyStore and never exported or hardcoded.
 */
public final class AndroidKeyStoreCipher implements CryptoEngine {

    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final byte[] MAGIC = new byte[]{'N', 'X', 'E', '2'};
    private static final byte VERSION = 2;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int TAG_BYTES = TAG_BITS / 8;

    private final String alias;

    public AndroidKeyStoreCipher(String alias) {
        if (alias == null || alias.trim().isEmpty()) {
            throw new IllegalArgumentException("Keystore alias must not be empty");
        }
        this.alias = alias;
    }

    private synchronized SecretKey getOrCreateKey() throws GeneralSecurityException {
        try {
            KeyStore ks = KeyStore.getInstance(KEYSTORE_PROVIDER);
            ks.load(null);
            if (ks.containsAlias(alias)) {
                KeyStore.Entry entry = ks.getEntry(alias, null);
                if (entry instanceof KeyStore.SecretKeyEntry) {
                    SecretKey existing = ((KeyStore.SecretKeyEntry) entry).getSecretKey();
                    if (existing != null) return existing;
                }
                throw new GeneralSecurityException("Invalid keystore entry for alias");
            }
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER);
            KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build();
            kg.init(spec);
            return kg.generateKey();
        } catch (GeneralSecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new GeneralSecurityException("AndroidKeyStore initialization failed", e);
        }
    }

    @Override
    public byte[] encrypt(byte[] plaintext, byte[] aad) throws GeneralSecurityException {
        if (plaintext == null) throw new IllegalArgumentException("plaintext must not be null");
        SecretKey key = getOrCreateKey();
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, key);
        if (aad != null && aad.length > 0) {
            cipher.updateAAD(aad);
        }
        byte[] iv = cipher.getIV();
        if (iv == null || iv.length != IV_BYTES) {
            throw new GeneralSecurityException("Unexpected GCM IV length");
        }
        byte[] ciphertext = cipher.doFinal(plaintext);
        return encodeEnvelope(iv, ciphertext);
    }

    @Override
    public byte[] decrypt(byte[] envelope, byte[] aad) throws GeneralSecurityException {
        DecodedEnvelope decoded = decodeEnvelope(envelope);
        SecretKey key = getOrCreateKey();
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, decoded.iv));
        if (aad != null && aad.length > 0) {
            cipher.updateAAD(aad);
        }
        return cipher.doFinal(decoded.ciphertext);
    }

    static byte[] encodeEnvelope(byte[] iv, byte[] ciphertext) {
        ByteBuffer buf = ByteBuffer.allocate(MAGIC.length + 2 + iv.length + ciphertext.length);
        buf.put(MAGIC);
        buf.put(VERSION);
        buf.put((byte) iv.length);
        buf.put(iv);
        buf.put(ciphertext);
        return buf.array();
    }

    static DecodedEnvelope decodeEnvelope(byte[] envelope) throws GeneralSecurityException {
        int minLen = MAGIC.length + 2 + IV_BYTES + TAG_BYTES;
        if (envelope == null || envelope.length < minLen) {
            throw new GeneralSecurityException("Corrupted or truncated encrypted envelope");
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (envelope[i] != MAGIC[i]) {
                throw new GeneralSecurityException("Invalid encrypted envelope header");
            }
        }
        if (envelope[4] != VERSION) {
            throw new GeneralSecurityException("Unsupported encrypted envelope version");
        }
        int ivLen = envelope[5] & 0xFF;
        if (ivLen != IV_BYTES || envelope.length < MAGIC.length + 2 + ivLen + TAG_BYTES) {
            throw new GeneralSecurityException("Invalid GCM IV metadata");
        }
        byte[] iv = Arrays.copyOfRange(envelope, 6, 6 + ivLen);
        byte[] ct = Arrays.copyOfRange(envelope, 6 + ivLen, envelope.length);
        return new DecodedEnvelope(iv, ct);
    }

    static final class DecodedEnvelope {
        final byte[] iv;
        final byte[] ciphertext;
        DecodedEnvelope(byte[] iv, byte[] ciphertext) {
            this.iv = iv;
            this.ciphertext = ciphertext;
        }
    }

    /**
     * Ephemeral in-memory AES-256-GCM engine strictly for JVM unit/Robolectric tests where
     * the AndroidKeyStore provider is unavailable. Uses a freshly generated random key per instance.
     */
    public static final class EphemeralTestEngine implements CryptoEngine {
        private final SecretKey key;
        private final SecureRandom rng = new SecureRandom();

        public EphemeralTestEngine() throws GeneralSecurityException {
            KeyGenerator kg = KeyGenerator.getInstance("AES");
            kg.init(256, rng);
            this.key = kg.generateKey();
        }

        @Override
        public byte[] encrypt(byte[] plaintext, byte[] aad) throws GeneralSecurityException {
            if (plaintext == null) throw new IllegalArgumentException("plaintext must not be null");
            byte[] iv = new byte[IV_BYTES];
            rng.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            if (aad != null && aad.length > 0) cipher.updateAAD(aad);
            byte[] ct = cipher.doFinal(plaintext);
            return encodeEnvelope(iv, ct);
        }

        @Override
        public byte[] decrypt(byte[] envelope, byte[] aad) throws GeneralSecurityException {
            DecodedEnvelope decoded = decodeEnvelope(envelope);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, decoded.iv));
            if (aad != null && aad.length > 0) cipher.updateAAD(aad);
            return cipher.doFinal(decoded.ciphertext);
        }
    }
}
