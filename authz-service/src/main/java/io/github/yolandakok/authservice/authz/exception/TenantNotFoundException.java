package io.github.yolandakok.authservice.authz.exception;

public class TenantNotFoundException extends RuntimeException {

    public TenantNotFoundException() {
        super("Tenant not found");
    }
}
