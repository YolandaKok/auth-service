package io.github.yolandakok.authservice.authz.exception;

/**
 * Tenant-scoped data was requested while no tenant was resolved for the current request. Unresolvable tenant means deny.
 */
public class TenantContextMissingException extends RuntimeException {

    public TenantContextMissingException() {
        super("No tenant is resolved for the current request");
    }
}
