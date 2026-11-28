package io.github.yolandakok.authservice.authz.exception;

public class TenantAdminAlreadyExistsException extends RuntimeException {

    public TenantAdminAlreadyExistsException(String adminEmail) {
        super("A user with the initial admin email '" + adminEmail + "' already exists");
    }
}
