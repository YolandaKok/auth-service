package io.github.yolandakok.authservice.authz.service;

import io.github.yolandakok.authservice.authz.dto.CreateTenantRequest;
import io.github.yolandakok.authservice.authz.dto.CreatedTenantResponse;
import io.github.yolandakok.authservice.authz.dto.MeResponse;
import io.github.yolandakok.authservice.authz.exception.KeycloakUnavailableException;
import io.github.yolandakok.authservice.authz.exception.KeycloakUserAlreadyExistsException;
import io.github.yolandakok.authservice.authz.exception.TenantAdminAlreadyExistsException;
import io.github.yolandakok.authservice.authz.exception.TenantNameAlreadyExistsException;
import io.github.yolandakok.authservice.authz.exception.TenantNotFoundException;
import io.github.yolandakok.authservice.authz.exception.TenantProvisioningException;
import io.github.yolandakok.authservice.authz.keycloak.KeycloakClient;
import io.github.yolandakok.authservice.authz.mapper.TenantMapper;
import io.github.yolandakok.authservice.authz.model.AppUser;
import io.github.yolandakok.authservice.authz.model.Tenant;
import io.github.yolandakok.authservice.authz.repository.AppUserRepository;
import io.github.yolandakok.authservice.authz.repository.TenantRepository;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TenantService {

    private static final Logger LOG = LoggerFactory.getLogger(TenantService.class);

    private final TenantRepository tenantRepository;
    private final AppUserRepository appUserRepository;
    private final KeycloakClient keycloakClient;
    private final TemporaryPasswordGenerator passwordGenerator;
    private final TenantMapper tenantMapper;
    private final TenantContext tenantContext;

    public TenantService(TenantRepository tenantRepository, AppUserRepository appUserRepository,
            KeycloakClient keycloakClient, TemporaryPasswordGenerator passwordGenerator, TenantMapper tenantMapper,
            TenantContext tenantContext) {
        this.tenantRepository = tenantRepository;
        this.appUserRepository = appUserRepository;
        this.keycloakClient = keycloakClient;
        this.passwordGenerator = passwordGenerator;
        this.tenantMapper = tenantMapper;
        this.tenantContext = tenantContext;
    }

    /**
     * Creates a tenant, its Keycloak organization and its initial Tenant Admin. If any step after the organization
     * exists fails, the Keycloak objects already created are deleted best-effort and the transaction rolls back.
     */
    @Transactional
    public CreatedTenantResponse createTenant(CreateTenantRequest request) {
        String name = request.name().trim();
        String adminEmail = request.adminEmail().trim().toLowerCase(Locale.ROOT);
        if (tenantRepository.existsByNameIgnoreCase(name)) {
            throw new TenantNameAlreadyExistsException(name);
        }

        UUID tenantId = UUID.randomUUID();
        String temporaryPassword = passwordGenerator.generate();
        String organizationId = null;
        String userId = null;
        try {
            organizationId = keycloakClient.createOrganization(tenantId.toString(), name);
            userId = keycloakClient.createMemberWithTemporaryPassword(organizationId, adminEmail, temporaryPassword);
            Tenant tenant = tenantRepository.saveAndFlush(new Tenant(tenantId, name, organizationId));
            appUserRepository.saveAndFlush(new AppUser(UUID.fromString(userId), tenantId, adminEmail, true));
            return tenantMapper.toResponse(tenant, adminEmail, temporaryPassword);
        } catch (RuntimeException failure) {
            compensate(tenantId, userId, organizationId);
            throw translate(failure, tenantId, name, adminEmail);
        }
    }

    /**
     * Describes the caller of the current request: tenant, subject and Tenant Admin flag, from the token only.
     */
    public MeResponse describeCaller() {
        UUID tenantId = tenantContext.requireTenantId();
        Tenant tenant = tenantRepository.findById(tenantId).orElseThrow(() -> new TenantNotFoundException(tenantId));
        return tenantMapper.toMe(tenant, tenantContext);
    }

    /**
     * Disables a tenant: marks it disabled and disables its Keycloak organization and its users, so that nobody in it
     * can obtain a token. The users are the organization's members as Keycloak lists them, so members that were added
     * outside this service are covered. Repeating the call repairs a half-done state (a failure midway leaves some
     * Keycloak objects disabled while the database change is rolled back). If Keycloak fails, the database change is
     * rolled back.
     */
    @Transactional
    public void disableTenant(UUID tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId).orElseThrow(() -> new TenantNotFoundException(tenantId));
        tenant.disable(Instant.now());
        tenantRepository.saveAndFlush(tenant);
        try {
            keycloakClient.disableOrganization(tenant.getKeycloakOrganizationId());
            for (String memberId : keycloakClient.memberIds(tenant.getKeycloakOrganizationId())) {
                keycloakClient.disableUser(memberId);
            }
        } catch (KeycloakUnavailableException failure) {
            throw new TenantProvisioningException("disable", tenantId.toString(), failure);
        }
        LOG.info("Disabled tenant {}", tenantId);
    }

    private void compensate(UUID tenantId, String userId, String organizationId) {
        if (userId != null) {
            try {
                keycloakClient.deleteUser(userId);
            } catch (RuntimeException ignored) {
                LOG.warn("Could not delete the Keycloak user of failed tenant {}", tenantId);
            }
        }
        if (organizationId != null) {
            try {
                keycloakClient.deleteOrganization(organizationId);
            } catch (RuntimeException ignored) {
                LOG.warn("Could not delete the Keycloak organization of failed tenant {}", tenantId);
            }
        }
    }

    private static RuntimeException translate(RuntimeException failure, UUID tenantId, String name, String adminEmail) {
        if (failure instanceof KeycloakUserAlreadyExistsException) {
            return new TenantAdminAlreadyExistsException(adminEmail);
        }
        if (failure instanceof KeycloakUnavailableException) {
            return new TenantProvisioningException("creation", name + " (" + tenantId + ")", failure);
        }
        return failure;
    }
}
