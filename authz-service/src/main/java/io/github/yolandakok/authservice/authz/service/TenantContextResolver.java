package io.github.yolandakok.authservice.authz.service;

import io.github.yolandakok.authservice.authz.exception.TenantAccessDeniedException;
import io.github.yolandakok.authservice.authz.model.AppUser;
import io.github.yolandakok.authservice.authz.model.Tenant;
import io.github.yolandakok.authservice.authz.repository.AppUserRepository;
import io.github.yolandakok.authservice.authz.repository.TenantRepository;
import java.util.Collection;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Resolves the tenant and the user of a request from the verified token alone (AD-1): the organization claim must hold
 * exactly one alias, the alias is the tenant id, the tenant must exist and not be disabled, and the subject must have a
 * user row in that tenant.
 */
@Service
public class TenantContextResolver {

    private final TenantRepository tenantRepository;
    private final AppUserRepository appUserRepository;
    private final TenantContext tenantContext;

    public TenantContextResolver(TenantRepository tenantRepository, AppUserRepository appUserRepository,
            TenantContext tenantContext) {
        this.tenantRepository = tenantRepository;
        this.appUserRepository = appUserRepository;
        this.tenantContext = tenantContext;
    }

    /**
     * Fills the {@link TenantContext} of the current request.
     *
     * @param organizationClaim the raw {@code organization} claim of the token (null when absent)
     * @param subject           the {@code sub} claim of the token
     * @return whether the user is a Tenant Admin
     * @throws TenantAccessDeniedException if the token does not resolve to an active tenant and a known user
     */
    public boolean resolve(Object organizationClaim, String subject) {
        UUID tenantId = tenantIdOf(organizationClaim);
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new TenantAccessDeniedException("tenant " + tenantId + " does not exist"));
        if (tenant.isDisabled()) {
            throw new TenantAccessDeniedException("tenant " + tenantId + " is disabled");
        }
        UUID userId = userIdOf(subject, tenantId);
        // The tenant is set first so that the tenant-scoped lookup below can read it.
        tenantContext.resolve(tenantId, subject, false);
        AppUser user = appUserRepository.findCurrentTenantUser(userId)
                .orElseThrow(() -> new TenantAccessDeniedException(
                        "subject " + subject + " has no user in tenant " + tenantId));
        tenantContext.resolve(tenantId, subject, user.isTenantAdmin());
        return user.isTenantAdmin();
    }

    private static UUID tenantIdOf(Object organizationClaim) {
        if (!(organizationClaim instanceof Collection<?> aliases) || aliases.size() != 1) {
            int count = organizationClaim instanceof Collection<?> aliases ? aliases.size() : 0;
            throw new TenantAccessDeniedException("the organization claim must hold exactly one alias but holds " + count);
        }
        Object alias = aliases.iterator().next();
        try {
            return UUID.fromString(String.valueOf(alias));
        } catch (IllegalArgumentException e) {
            throw new TenantAccessDeniedException("the organization alias '" + alias + "' is not a tenant id");
        }
    }

    private static UUID userIdOf(String subject, UUID tenantId) {
        try {
            return UUID.fromString(String.valueOf(subject));
        } catch (IllegalArgumentException e) {
            throw new TenantAccessDeniedException("subject '" + subject + "' is not a user id in tenant " + tenantId);
        }
    }
}
