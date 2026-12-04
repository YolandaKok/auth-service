package io.github.yolandakok.authservice.authz.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * An application enabled for a tenant. A row exists exactly while the application is enabled.
 */
@Entity
@Table(name = "tenant_application")
@IdClass(TenantApplicationId.class)
public class TenantApplication {

    @Id
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Id
    @Column(name = "application_id", nullable = false)
    private UUID applicationId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected TenantApplication() {
    }

    public TenantApplication(UUID tenantId, UUID applicationId) {
        this.tenantId = tenantId;
        this.applicationId = applicationId;
        this.createdAt = Instant.now();
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getApplicationId() {
        return applicationId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
