package io.github.yolandakok.authservice.authz.keycloak;

import io.github.yolandakok.authservice.authz.exception.KeycloakUnavailableException;
import io.github.yolandakok.authservice.authz.exception.KeycloakUserAlreadyExistsException;

/**
 * The only way the rest of the service talks to Keycloak administration. Signatures use neutral types so that
 * nothing outside this package depends on Keycloak.
 */
public interface KeycloakClient {

    /**
     * Creates an organization and returns its id.
     */
    String createOrganization(String alias, String name);

    /**
     * Deletes an organization; an unknown id is a no-op.
     *
     * @throws KeycloakUnavailableException if Keycloak cannot be reached or rejects the call
     */
    void deleteOrganization(String organizationId);

    /**
     * Creates a user with a temporary password (changed at first login), makes it a member of the organization and
     * returns its subject.
     *
     * @throws KeycloakUserAlreadyExistsException if a user with this email already exists; nothing is created
     * @throws KeycloakUnavailableException       if Keycloak cannot be reached or rejects the call
     */
    String createMemberWithTemporaryPassword(String organizationId, String email, String temporaryPassword);

    /**
     * Deletes a user; an unknown id is a no-op. Deleting an organization does not delete its users.
     *
     * @throws KeycloakUnavailableException if Keycloak cannot be reached or rejects the call
     */
    void deleteUser(String userId);
}
