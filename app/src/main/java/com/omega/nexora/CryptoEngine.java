package com.omega.nexora;

import java.security.GeneralSecurityException;

/** Authenticated encryption abstraction for local sensitive data at rest. */
public interface CryptoEngine {
    byte[] encrypt(byte[] plaintext, byte[] aad) throws GeneralSecurityException;
    byte[] decrypt(byte[] envelope, byte[] aad) throws GeneralSecurityException;
}
