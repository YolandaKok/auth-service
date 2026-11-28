package io.github.yolandakok.authservice.authz.exception;

import java.util.UUID;

public class TenantNotFoundException extends RuntimeException {

    public TenantNotFoundException(UUID tenantId) {
        super("Tenant " + tenantId + " not found");
    }
}
