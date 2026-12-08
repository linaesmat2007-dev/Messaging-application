package com.csen503.chat.store;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Salted SHA-256 password hashing.
 * We never store the password itself: only a random salt and the hash of (salt + password).
 */
public final class PasswordHasher {

    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordHasher() {}

    /** Makes a new random 16-byte salt, returned as hex text. */
    public static String newSalt() {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt); // cryptographically secure randomness
        return HexFormat.of().formatHex(salt);
    }

    /** hash = SHA-256(salt + password), returned as hex text. */
    public static String hash(String saltHex, String password) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(saltHex.getBytes(StandardCharsets.UTF_8));
            byte[] digest = sha.digest(password.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is guaranteed to exist in every Java installation.
            throw new IllegalStateException(e);
        }
    }

    /** Re-hashes the typed password with the stored salt and compares with the stored hash. */
    public static boolean matches(String saltHex, String password, String expectedHash) {
        byte[] a = hash(saltHex, password).getBytes(StandardCharsets.UTF_8);
        byte[] b = expectedHash.getBytes(StandardCharsets.UTF_8);
        // isEqual takes the same time whatever the input, which stops timing attacks.
        return MessageDigest.isEqual(a, b);
    }
}