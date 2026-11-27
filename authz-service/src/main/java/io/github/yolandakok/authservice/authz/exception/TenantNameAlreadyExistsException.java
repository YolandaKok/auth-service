package io.github.yolandakok.authservice.authz.exception;

public class TenantNameAlreadyExistsException extends RuntimeException {

    public TenantNameAlreadyExistsException() {
        super("A tenant with this name already exists");
    }
}
