package io.github.yolandakok.authservice.authz.repository;

import io.github.yolandakok.authservice.authz.model.AppUser;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

    /**
     * The user with this id in the tenant of the current request; never a user of another tenant (AD-2). The tenant
     * comes from {@code TenantContext}, so a request without a resolved tenant fails instead of reading everything.
     */
    @Query("select u from AppUser u where u.id = :id and u.tenantId = :#{@tenantContext.requireTenantId()}")
    Optional<AppUser> findCurrentTenantUser(@Param("id") UUID id);

}
