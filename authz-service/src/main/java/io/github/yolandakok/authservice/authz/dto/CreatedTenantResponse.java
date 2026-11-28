package io.github.yolandakok.authservice.authz.dto;

import java.util.UUID;

/**
 * The result of creating a tenant. The temporary password is shown here once and never stored.
 */
public record CreatedTenantResponse(UUID id, String name, String adminEmail, String temporaryPassword) {
}
