package io.github.yolandakok.authservice.authz.repository;

import io.github.yolandakok.authservice.authz.model.TenantApplication;
import io.github.yolandakok.authservice.authz.model.TenantApplicationId;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TenantApplicationRepository extends JpaRepository<TenantApplication, TenantApplicationId> {

    /**
     * Enables an application for a tenant named by a Platform Admin. An insert that ignores an existing row, so
     * repeating it, or two calls at once, never fails. Returns 1 when the row was created and 0 when it already existed.
     */
    @Modifying
    @Query(nativeQuery = true, value = "INSERT INTO tenant_application (tenant_id, application_id, created_at) "
            + "VALUES (:tenantId, :applicationId, now()) ON CONFLICT DO NOTHING")
    int enable(@Param("tenantId") UUID tenantId, @Param("applicationId") UUID applicationId);

    /** Removes only the enablement. Returns 1 when it was enabled and 0 when it was not. */
    @Modifying
    @Query("delete from TenantApplication ta where ta.tenantId = :tenantId and ta.applicationId = :applicationId")
    int disable(@Param("tenantId") UUID tenantId, @Param("applicationId") UUID applicationId);

    /**
     * Whether the application is enabled for the tenant of the current request. The tenant comes from the token only
     * (AD-1, AD-2); a request without a resolved tenant fails. Roles and permissions of an application are allowed
     * only when this is true.
     */
    @Query("select count(ta) > 0 from TenantApplication ta where ta.applicationId = :applicationId "
            + "and ta.tenantId = :#{@tenantContext.requireTenantId()}")
    boolean existsForCurrentTenant(@Param("applicationId") UUID applicationId);
}
