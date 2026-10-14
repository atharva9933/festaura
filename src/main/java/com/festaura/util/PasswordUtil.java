package com.festaura.util;

import org.mindrot.jbcrypt.BCrypt;

public class PasswordUtil {

    public static String hash(String plainPassword) {
        if (plainPassword == null) {
            throw new IllegalArgumentException("Password must not be null");
        }
        return BCrypt.hashpw(plainPassword, BCrypt.gensalt(10));
    }

    /** False (never an exception) for null input or a malformed / non-$2a$ hash. */
    public static boolean verify(String plainPassword, String hashedPassword) {
        if (plainPassword == null || hashedPassword == null || !hashedPassword.startsWith("$2a$")) {
            return false;
        }
        try {
            return BCrypt.checkpw(plainPassword, hashedPassword);
        } catch (RuntimeException e) {
            // jBCrypt throws IllegalArgumentException or StringIndexOutOfBounds on corrupt hashes
            return false;
        }
    }
}
