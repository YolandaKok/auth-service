package io.github.yolandakok.authservice.authz.service;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/**
 * Generates the one-time temporary password of an initial Tenant Admin.
 */
@Component
public class TemporaryPasswordGenerator {

    static final int LENGTH = 24;
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";

    private final SecureRandom random = new SecureRandom();

    public String generate() {
        StringBuilder password = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            password.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return password.toString();
    }
}
