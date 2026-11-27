package io.github.yolandakok.authservice.authz.service;

public class TenantNameAlreadyExistsException extends RuntimeException {

    public TenantNameAlreadyExistsException() {
        super("A tenant with this name already exists");
    }
}
