/*
 * Student Registration Numbers:
 * CSY23106
 * CSY23094
 * CSY24117
 */

package netgame;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

/**
 * Utility class that provides password hashing and verification.
 * Passwords are never stored in plain text.

 * Storage format:
 * saltHex:hashHex

 * Hashing strategy:
 * SHA-256(salt + password)

 * Security notes:
 * - Uses a cryptographically secure random salt.
 * - Uses constant-time comparison to mitigate timing attacks.
 * - No external dependencies are required.
 */
public class PasswordUtil {

    // Secure random generator used for creating password salts.
    private static final SecureRandom RNG = new SecureRandom();

    /**
     * Generates a salted SHA-256 hash for a given password.
     * The returned value contains both the salt and the hash,
     * encoded as hexadecimal and separated by a colon.

     * @param password the plain text password (null treated as empty)
     * @return a string in the format "saltHex:hashHex"
     */
    public static String hash(String password) {
        if (password == null) password = "";

        // Generate a random 16-byte salt.
        byte[] salt = new byte[16];
        RNG.nextBytes(salt);

        // Compute SHA-256(salt + password).
        byte[] digest = sha256(concat(salt, password.getBytes(StandardCharsets.UTF_8)));

        // Return combined salt and hash as hexadecimal strings.
        return toHex(salt) + ":" + toHex(digest);
    }

    /**
     * Verifies a plain text password against a stored salted hash.
     * The stored value must follow the "saltHex:hashHex" format.

     * @param password the password provided by the user (null treated as empty)
     * @param stored   the stored salted hash
     * @return true if the password matches, false otherwise
     */
    public static boolean verify(String password, String stored) {
        if (password == null) password = "";
        if (stored == null) return false;

        // Split stored value into salt and expected hash.
        String[] parts = stored.split(":", 2);
        if (parts.length != 2) return false;

        // Decode hexadecimal salt and hash.
        byte[] salt = fromHex(parts[0]);
        byte[] expected = fromHex(parts[1]);

        // Recompute hash using the provided password.
        byte[] actual = sha256(concat(salt, password.getBytes(StandardCharsets.UTF_8)));

        // Compare hashes using constant-time comparison.
        return constantTimeEquals(expected, actual);
    }

    // ----------------- helper methods -----------------

    /**
     * Computes a SHA-256 digest for the given byte array.

     * @param data input data
     * @return SHA-256 hash bytes
     */
    private static byte[] sha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return md.digest(data);
        } catch (NoSuchAlgorithmException e) {
            // This should never happen on a standard Java platform.
            throw new RuntimeException("SHA-256 not supported", e);
        }
    }

    /**
     * Concatenates two byte arrays into a new array.

     * @param a first byte array
     * @param b second byte array
     * @return combined byte array
     */
    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    /**
     * Compares two byte arrays in constant time.
     * This prevents timing attacks by avoiding early termination.

     * @param a first byte array
     * @param b second byte array
     * @return true if arrays are equal, false otherwise
     */
    private static boolean constantTimeEquals(byte[] a, byte[] b) {
        if (a == null || b == null) return false;
        if (a.length != b.length) return false;
        int diff = 0;
        for (int i = 0; i < a.length; i++) diff |= (a[i] ^ b[i]);
        return diff == 0;
    }

    /**
     * Converts a byte array into a lowercase hexadecimal string.

     * @param bytes input byte array
     * @return hexadecimal string representation
     */
    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte x : bytes) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    /**
     * Converts a hexadecimal string into a byte array.

     * @param hex hexadecimal string
     * @return decoded byte array
     * @throws IllegalArgumentException if the string is not valid hex
     */
    private static byte[] fromHex(String hex) {
        if (hex == null) return new byte[0];
        hex = hex.trim();
        if (hex.length() % 2 != 0) throw new IllegalArgumentException("Invalid hex length");

        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16);
            int lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) throw new IllegalArgumentException("Invalid hex char");
            out[i] = (byte) ((hi << 4) + lo);
        }
        return out;
    }
}
