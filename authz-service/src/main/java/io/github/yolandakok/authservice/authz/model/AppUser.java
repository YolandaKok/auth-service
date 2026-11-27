package io.github.yolandakok.authservice.authz.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * An application user, keyed by its Keycloak subject.
 */
@Entity
@Table(name = "app_user")
public class AppUser implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 320)
    private String email;

    @Column(name = "tenant_admin", nullable = false)
    private boolean tenantAdmin;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // The id is assigned by the service, so Spring Data must persist (insert), never merge: a merge would
    // silently overwrite an existing row that has the same id.
    @Transient
    private boolean newEntity = true;

    protected AppUser() {
    }

    public AppUser(UUID id, UUID tenantId, String email, boolean tenantAdmin) {
        this.id = id;
        this.tenantId = tenantId;
        this.email = email;
        this.tenantAdmin = tenantAdmin;
        this.createdAt = Instant.now();
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return newEntity;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.newEntity = false;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getEmail() {
        return email;
    }

    public boolean isTenantAdmin() {
        return tenantAdmin;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
