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
 * An application that relies on the authorization service, registered by the Platform Admin. It records the key, the
 * name and the Keycloak client id; the client itself lives in the realm.
 */
@Entity
@Table(name = "application")
public class Application implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "app_key", nullable = false, length = 64)
    private String key;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "keycloak_client_id", nullable = false, length = 255)
    private String keycloakClientId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // The id is assigned by the service, so Spring Data must persist (insert), never merge.
    @Transient
    private boolean newEntity = true;

    protected Application() {
    }

    public Application(UUID id, String key, String name, String keycloakClientId) {
        this.id = id;
        this.key = key;
        this.name = name;
        this.keycloakClientId = keycloakClientId;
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

    public String getKey() {
        return key;
    }

    public String getName() {
        return name;
    }

    public String getKeycloakClientId() {
        return keycloakClientId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
