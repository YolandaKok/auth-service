package io.github.yolandakok.authservice.authz.exception;

public class TenantNameAlreadyExistsException extends RuntimeException {

    public TenantNameAlreadyExistsException(String name) {
        super("A tenant named '" + name + "' already exists");
    }
}
