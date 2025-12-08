package org.example.danbainoso.utils;

import org.mindrot.jbcrypt.BCrypt;

public class EncryptionUtil {

    private static final int BCRYPT_ROUNDS = 10;

    /**
     * Hash a password using BCrypt
     * @param plainPassword The plain text password
     * @return Hashed password
     */
    public static String hashPassword(String plainPassword) {
        return BCrypt.hashpw(plainPassword, BCrypt.gensalt(BCRYPT_ROUNDS));
    }

    /**
     * Verify a password against a hash
     * @param plainPassword The plain text password
     * @param hashedPassword The hashed password to check against
     * @return true if password matches, false otherwise
     */
    public static boolean verifyPassword(String plainPassword, String hashedPassword) {
        try {
            return BCrypt.checkpw(plainPassword, hashedPassword);
        } catch (Exception e) {
            LoggerUtil.error("Error verifying password", e);
            return false;
        }
    }

    /**
     * Check if a password meets minimum security requirements
     * @param password The password to check
     * @return true if password is strong enough
     */
    public static boolean isPasswordStrong(String password) {
        if (password == null || password.length() < 6) {
            return false;
        }

        // Check for at least one number and one letter
        boolean hasNumber = password.matches(".*\\d.*");
        boolean hasLetter = password.matches(".*[a-zA-Z].*");

        return hasNumber && hasLetter;
    }

    /**
     * Generate a random salt (for future use if needed)
     * @return Random salt string
     */
    public static String generateSalt() {
        return BCrypt.gensalt(BCRYPT_ROUNDS);
    }
}