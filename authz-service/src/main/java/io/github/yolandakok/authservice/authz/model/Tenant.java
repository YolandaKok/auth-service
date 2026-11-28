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
 * One company. Its Keycloak organization alias is this tenant's id.
 */
@Entity
@Table(name = "tenant")
public class Tenant implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "keycloak_organization_id", nullable = false, length = 64)
    private String keycloakOrganizationId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "disabled_at")
    private Instant disabledAt;

    // The id is assigned by the service, so Spring Data must persist (insert), never merge: a merge would
    // silently overwrite an existing row that has the same id.
    @Transient
    private boolean newEntity = true;

    protected Tenant() {
    }

    public Tenant(UUID id, String name, String keycloakOrganizationId) {
        this.id = id;
        this.name = name;
        this.keycloakOrganizationId = keycloakOrganizationId;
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

    public String getName() {
        return name;
    }

    public String getKeycloakOrganizationId() {
        return keycloakOrganizationId;
    }

    public boolean isDisabled() {
        return disabledAt != null;
    }

    public Instant getDisabledAt() {
        return disabledAt;
    }

    /** Marks the tenant disabled; a tenant that is already disabled keeps its original timestamp. */
    public void disable(Instant when) {
        if (disabledAt == null) {
            this.disabledAt = when;
        }
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
