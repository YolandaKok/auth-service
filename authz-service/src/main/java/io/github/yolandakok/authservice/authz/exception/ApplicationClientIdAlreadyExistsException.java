package io.github.yolandakok.authservice.authz.exception;

public class ApplicationClientIdAlreadyExistsException extends RuntimeException {

    public ApplicationClientIdAlreadyExistsException(String clientId) {
        super("An application with Keycloak client id '" + clientId + "' already exists");
    }
}
