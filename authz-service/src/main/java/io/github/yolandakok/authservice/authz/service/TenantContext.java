package io.github.yolandakok.authservice.authz.service;

import io.github.yolandakok.authservice.authz.exception.TenantContextMissingException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;

/**
 * The tenant and caller of the current request, resolved from the verified token only. Repositories take the tenant
 * from here; nothing the caller sends can change it.
 */
@Component
@RequestScope
public class TenantContext {

    private UUID tenantId;
    private String subject;
    private boolean tenantAdmin;

    void resolve(UUID tenantId, String subject, boolean tenantAdmin) {
        this.tenantId = tenantId;
        this.subject = subject;
        this.tenantAdmin = tenantAdmin;
    }

    /** The tenant of this request; a request without a resolved tenant is denied. */
    public UUID requireTenantId() {
        if (tenantId == null) {
            throw new TenantContextMissingException();
        }
        return tenantId;
    }

    /** The tenant of this request, or empty when none was resolved (for logging; never use it to scope data). */
    public Optional<UUID> findTenantId() {
        return Optional.ofNullable(tenantId);
    }

    public String getSubject() {
        return subject;
    }

    public boolean isTenantAdmin() {
        return tenantAdmin;
    }
}
