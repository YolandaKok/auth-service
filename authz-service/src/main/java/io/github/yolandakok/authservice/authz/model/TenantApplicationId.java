package io.github.yolandakok.authservice.authz.model;

import java.io.Serializable;
import java.util.UUID;

/**
 * The composite key of {@link TenantApplication}.
 */
public record TenantApplicationId(UUID tenantId, UUID applicationId) implements Serializable {
}
