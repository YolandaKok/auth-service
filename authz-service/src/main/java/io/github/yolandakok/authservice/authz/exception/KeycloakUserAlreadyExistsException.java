package io.github.yolandakok.authservice.authz.exception;

public class KeycloakUserAlreadyExistsException extends RuntimeException {

    public KeycloakUserAlreadyExistsException(String email) {
        super("A Keycloak user with the email '" + email + "' already exists");
    }
}
