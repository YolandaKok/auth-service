package io.github.yolandakok.authservice.authz.keycloak;

import io.github.yolandakok.authservice.authz.exception.KeycloakUnavailableException;
import io.github.yolandakok.authservice.authz.exception.KeycloakUserAlreadyExistsException;
import java.util.List;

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
     * Marks an organization disabled; an unknown id is a no-op and an already disabled organization stays disabled.
     * This does not stop its members from authenticating: disable them with {@link #disableUser}, using
     * {@link #memberIds} for the list.
     *
     * @throws KeycloakUnavailableException if Keycloak cannot be reached or rejects the call
     */
    void disableOrganization(String organizationId);

    /**
     * Returns the subjects of every member of an organization, as Keycloak knows them; an unknown id gives an empty
     * list.
     *
     * @throws KeycloakUnavailableException if Keycloak cannot be reached or rejects the call
     */
    List<String> memberIds(String organizationId);

    /**
     * Disables a user so that it can no longer authenticate; an unknown id is a no-op. A disabled organization does
     * not stop its members from logging in, so the members are disabled one by one.
     *
     * @throws KeycloakUnavailableException if Keycloak cannot be reached or rejects the call
     */
    void disableUser(String userId);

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
