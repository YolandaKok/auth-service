package io.github.yolandakok.authservice.authz.dto;

import java.util.UUID;

/**
 * A registered application.
 */
public record ApplicationResponse(UUID id, String key, String name, String clientId) {
}
