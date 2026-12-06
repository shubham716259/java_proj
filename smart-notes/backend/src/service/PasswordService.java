package service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;

/**
 * Password hashing and verification service.
 * Uses salted PBKDF2-HMAC-SHA256 (120,000 iterations) for all new passwords,
 * and supports transparent verification + migration of legacy 64-char SHA-256 hashes.
 */
public class PasswordService {

    private static final String PREFIX = "pbkdf2_sha256";
    private static final int DEFAULT_ITERATIONS = 120_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public static class VerificationResult {
        private final boolean valid;
        private final boolean needsRehash;

        public VerificationResult(boolean valid, boolean needsRehash) {
            this.valid = valid;
            this.needsRehash = needsRehash;
        }

        public boolean isValid() {
            return valid;
        }

        public boolean needsRehash() {
            return needsRehash;
        }
    }

    public String hashPassword(String rawPassword) {
        if (rawPassword == null) {
            throw new IllegalArgumentException("Password cannot be null");
        }
        byte[] salt = new byte[SALT_BYTES];
        SECURE_RANDOM.nextBytes(salt);
        byte[] hash = pbkdf2(rawPassword.toCharArray(), salt, DEFAULT_ITERATIONS, KEY_BITS);
        return PREFIX + "$" + DEFAULT_ITERATIONS + "$"
                + Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(hash);
    }

    public VerificationResult verify(String rawPassword, String storedHash) {
        if (rawPassword == null || storedHash == null || storedHash.isEmpty()) {
            return new VerificationResult(false, false);
        }

        if (storedHash.startsWith(PREFIX + "$")) {
            String[] parts = storedHash.split("\\$");
            if (parts.length != 4) {
                return new VerificationResult(false, false);
            }
            try {
                int iterations = Integer.parseInt(parts[1]);
                byte[] salt = Base64.getDecoder().decode(parts[2]);
                byte[] expected = Base64.getDecoder().decode(parts[3]);
                byte[] actual = pbkdf2(rawPassword.toCharArray(), salt, iterations, expected.length * 8);
                boolean matches = MessageDigest.isEqual(expected, actual);
                return new VerificationResult(matches, matches && iterations < DEFAULT_ITERATIONS);
            } catch (IllegalArgumentException e) {
                return new VerificationResult(false, false);
            }
        }

        // Backward compatibility for legacy root-app accounts stored as 64-char hex SHA-256.
        if (storedHash.matches("^[0-9a-fA-F]{64}$")) {
            String legacyHex = legacySha256Hex(rawPassword);
            boolean matches = MessageDigest.isEqual(
                    legacyHex.toLowerCase().getBytes(StandardCharsets.UTF_8),
                    storedHash.toLowerCase().getBytes(StandardCharsets.UTF_8)
            );
            return new VerificationResult(matches, matches);
        }

        return new VerificationResult(false, false);
    }

    public String sha256Hex(String value) {
        return legacySha256Hex(value);
    }

    private byte[] pbkdf2(char[] password, byte[] salt, int iterations, int keyBits) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, keyBits);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return skf.generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("PBKDF2WithHmacSHA256 unavailable", e);
        }
    }

    private String legacySha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
