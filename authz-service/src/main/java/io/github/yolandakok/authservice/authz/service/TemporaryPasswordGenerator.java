package io.github.yolandakok.authservice.authz.service;

import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.stereotype.Component;

/**
 * Generates the one-time temporary password of an initial Tenant Admin.
 */
@Component
public class TemporaryPasswordGenerator {

    static final int RANDOM_BYTES = 18;

    private final SecureRandom random = new SecureRandom();

    /**
     * @return 24 URL-safe characters encoding 18 random bytes
     */
    public String generate() {
        byte[] bytes = new byte[RANDOM_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
