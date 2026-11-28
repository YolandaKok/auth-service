package io.github.yolandakok.authservice.authz.repository;

import io.github.yolandakok.authservice.authz.model.AppUser;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

    List<AppUser> findByTenantId(UUID tenantId);
}
