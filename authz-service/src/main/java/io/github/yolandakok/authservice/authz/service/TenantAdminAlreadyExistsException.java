package io.github.yolandakok.authservice.authz.service;

public class TenantAdminAlreadyExistsException extends RuntimeException {

    public TenantAdminAlreadyExistsException() {
        super("A user with the initial admin email already exists");
    }
}
