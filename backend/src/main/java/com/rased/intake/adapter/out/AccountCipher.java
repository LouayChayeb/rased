package com.rased.intake.adapter.out;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Encrypts full account numbers before they are stored (FR-CAS-07, SECURITY_DESIGN), so a copy of
 * the database or a backup doesn't expose them. Only the case screen decrypts them.
 *
 * <p>AES-256-GCM: GCM also detects any change to the stored bytes. A fresh random 12-byte IV per
 * value means two equal numbers give different ciphertexts. Stored layout: one version byte
 * ({@code 1}), the IV, then ciphertext with its 16-byte tag. The payment id is bound in as
 * "additional authenticated data", so a ciphertext copied onto another payment fails to decrypt.
 *
 * <p>The key comes from {@code ACCOUNT_ENCRYPTION_KEY} (32 random bytes, Base64): generate it with
 * {@code openssl rand -base64 32}. There is no default: the application refuses to start without
 * one rather than store numbers with a known key.
 */
@Component
public class AccountCipher {

    private static final byte VERSION = 1;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public AccountCipher(@Value("${rased.intake.account-key:}") String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalStateException(
                    "ACCOUNT_ENCRYPTION_KEY is not set: generate one with 'openssl rand -base64 32'");
        }
        byte[] raw = Base64.getDecoder().decode(base64Key.strip());
        if (raw.length != 32) {
            throw new IllegalStateException("ACCOUNT_ENCRYPTION_KEY must be 32 bytes (Base64), got " + raw.length);
        }
        this.key = new SecretKeySpec(raw, "AES");
    }

    public byte[] encrypt(String account, String context) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] sealed = cipher.doFinal(account.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(1 + IV_BYTES + sealed.length)
                    .put(VERSION)
                    .put(iv)
                    .put(sealed)
                    .array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("account encryption failed", e);
        }
    }

    /** @throws IllegalStateException wrong key, wrong context, or the bytes were changed */
    public String decrypt(byte[] stored, String context) {
        if (stored.length < 1 + IV_BYTES + TAG_BITS / 8 || stored[0] != VERSION) {
            throw new IllegalStateException("unknown account ciphertext format");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, stored, 1, IV_BYTES));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] plain = cipher.doFinal(stored, 1 + IV_BYTES, stored.length - 1 - IV_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            // No detail: the message must not help guess the key or the number.
            throw new IllegalStateException("account decryption failed");
        }
    }
}
