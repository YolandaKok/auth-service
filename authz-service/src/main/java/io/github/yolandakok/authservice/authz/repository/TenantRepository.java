package io.github.yolandakok.authservice.authz.repository;

import io.github.yolandakok.authservice.authz.model.Tenant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    boolean existsByNameIgnoreCase(String name);
}
