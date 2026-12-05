package io.github.yolandakok.authservice.authz.service;

import io.github.yolandakok.authservice.authz.exception.ApplicationNotFoundException;
import io.github.yolandakok.authservice.authz.exception.TenantNotFoundException;
import io.github.yolandakok.authservice.authz.model.Application;
import io.github.yolandakok.authservice.authz.repository.ApplicationRepository;
import io.github.yolandakok.authservice.authz.repository.TenantApplicationRepository;
import io.github.yolandakok.authservice.authz.repository.TenantRepository;
import java.util.UUID;
import lombok.AllArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Enables and disables registered applications for a tenant, a Platform Admin action on the tenant it names. Only the
 * enablement is stored here: the roles, assignments and permissions of an application are kept when it is disabled.
 */
@Service
@AllArgsConstructor
public class TenantApplicationService {

    private static final Logger LOG = LoggerFactory.getLogger(TenantApplicationService.class);

    private final TenantRepository tenantRepository;
    private final ApplicationRepository applicationRepository;
    private final TenantApplicationRepository tenantApplicationRepository;

    /** Enables the application for the tenant. Enabling again changes nothing. */
    @Transactional
    public void enable(UUID tenantId, String applicationKey) {
        Application application = requireBoth(tenantId, applicationKey);
        if (tenantApplicationRepository.enable(tenantId, application.getId()) == 1) {
            // Log the ids, never the key from the URL: the key is caller input and could carry line breaks.
            LOG.info("Enabled application {} for tenant {}", application.getId(), tenantId);
        }
    }

    /** Disables the application for the tenant, keeping everything the tenant stored for it. */
    @Transactional
    public void disable(UUID tenantId, String applicationKey) {
        Application application = requireBoth(tenantId, applicationKey);
        if (tenantApplicationRepository.disable(tenantId, application.getId()) == 1) {
            LOG.info("Disabled application {} for tenant {}", application.getId(), tenantId);
        }
    }

    private Application requireBoth(UUID tenantId, String applicationKey) {
        if (!tenantRepository.existsById(tenantId)) {
            throw new TenantNotFoundException(tenantId);
        }
        return applicationRepository.findByKey(applicationKey)
                .orElseThrow(() -> new ApplicationNotFoundException(applicationKey));
    }
}
