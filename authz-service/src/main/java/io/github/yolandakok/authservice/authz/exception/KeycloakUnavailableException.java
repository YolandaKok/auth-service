package io.github.yolandakok.authservice.authz.exception;

/**
 * Keycloak could not be reached or rejected an administration call. The message names the operation and the input it
 * was given (an id, alias or email, never a secret) but carries no Keycloak response text.
 */
public class KeycloakUnavailableException extends RuntimeException {

    public KeycloakUnavailableException(String operation, String target, Throwable cause) {
        super("Keycloak operation failed: " + operation + " [" + target + "]", cause);
    }
}
