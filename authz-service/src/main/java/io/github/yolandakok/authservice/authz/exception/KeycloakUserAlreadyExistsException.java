package io.github.yolandakok.authservice.authz.exception;

/**
 * A user with the requested email already exists in the realm, so it cannot be provisioned as a new member.
 */
public class KeycloakUserAlreadyExistsException extends RuntimeException {

    public KeycloakUserAlreadyExistsException() {
        super("A user with this email already exists");
    }
}
