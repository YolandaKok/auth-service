package io.github.yolandakok.authservice.authz.repository;

import io.github.yolandakok.authservice.authz.model.Application;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApplicationRepository extends JpaRepository<Application, UUID> {

    boolean existsByKey(String key);

    Optional<Application> findByKey(String key);

    boolean existsByKeycloakClientId(String keycloakClientId);
}
