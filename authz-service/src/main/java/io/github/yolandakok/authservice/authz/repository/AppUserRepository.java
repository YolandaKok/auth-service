package io.github.yolandakok.authservice.authz.repository;

import io.github.yolandakok.authservice.authz.model.AppUser;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

    /**
     * Stores the initial Tenant Admin of a tenant that is being created. The tenant id is explicit here, and only
     * here, because no tenant context exists yet while the tenant itself is being provisioned.
     */
    default AppUser saveInitialTenantAdmin(UUID tenantId, UUID subject, String email) {
        return saveAndFlush(new AppUser(subject, tenantId, email, true));
    }
}
