package io.github.yolandakok.authservice.authz.exception;

/**
 * Keycloak could not be reached or rejected a call. The message names the operation only, never Keycloak's response.
 */
public class KeycloakUnavailableException extends RuntimeException {

    public KeycloakUnavailableException(String operation, Throwable cause) {
        super("Keycloak operation failed: " + operation, cause);
    }
}
