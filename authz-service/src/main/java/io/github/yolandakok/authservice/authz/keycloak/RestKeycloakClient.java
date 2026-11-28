package io.github.yolandakok.authservice.authz.keycloak;

import io.github.yolandakok.authservice.authz.exception.KeycloakUnavailableException;
import io.github.yolandakok.authservice.authz.exception.KeycloakUserAlreadyExistsException;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * {@link KeycloakClient} backed by the Keycloak Admin REST API, authenticated as the authz-service service account.
 */
@Component
class RestKeycloakClient implements KeycloakClient {

    private final KeycloakProperties properties;
    private final RestClient restClient;

    RestKeycloakClient(KeycloakProperties properties, RestClient.Builder builder) {
        this.properties = properties;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        this.restClient = builder.baseUrl(properties.baseUrl()).requestFactory(requestFactory).build();
    }

    @Override
    public String createOrganization(String alias, String name) {
        try {
            ResponseEntity<Void> response = restClient.post()
                    .uri("/admin/realms/{realm}/organizations", properties.realm())
                    .headers(headers -> headers.setBearerAuth(accessToken()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("alias", alias, "name", name))
                    .retrieve()
                    .toBodilessEntity();
            return idFromLocation(response, "create organization");
        } catch (RestClientException e) {
            throw new KeycloakUnavailableException("create organization", e);
        }
    }

    @Override
    public void deleteOrganization(String organizationId) {
        try {
            restClient.delete()
                    .uri("/admin/realms/{realm}/organizations/{id}", properties.realm(), organizationId)
                    .headers(headers -> headers.setBearerAuth(accessToken()))
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            // Already gone: deleting is idempotent.
        } catch (RestClientException e) {
            throw new KeycloakUnavailableException("delete organization", e);
        }
    }

    @Override
    public void disableOrganization(String organizationId) {
        try {
            String token = accessToken();
            Map<String, Object> organization = restClient.get()
                    .uri("/admin/realms/{realm}/organizations/{id}", properties.realm(), organizationId)
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() { });
            if (organization == null) {
                throw new KeycloakUnavailableException("disable organization", new IllegalStateException("No body"));
            }
            // The update replaces the whole organization, so send back what was read with only the flag changed.
            Map<String, Object> disabled = new HashMap<>(organization);
            disabled.put("enabled", false);
            restClient.put()
                    .uri("/admin/realms/{realm}/organizations/{id}", properties.realm(), organizationId)
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(disabled)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            // Already gone: nothing to disable.
        } catch (RestClientException e) {
            throw new KeycloakUnavailableException("disable organization", e);
        }
    }

    @Override
    public void disableUser(String userId) {
        try {
            String token = accessToken();
            Map<String, Object> user = restClient.get()
                    .uri("/admin/realms/{realm}/users/{id}", properties.realm(), userId)
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() { });
            if (user == null) {
                throw new KeycloakUnavailableException("disable user", new IllegalStateException("No body"));
            }
            Map<String, Object> disabled = new HashMap<>(user);
            disabled.put("enabled", false);
            restClient.put()
                    .uri("/admin/realms/{realm}/users/{id}", properties.realm(), userId)
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(disabled)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            // Already gone: nothing to disable.
        } catch (RestClientException e) {
            throw new KeycloakUnavailableException("disable user", e);
        }
    }

    @Override
    public void deleteUser(String userId) {
        try {
            restClient.delete()
                    .uri("/admin/realms/{realm}/users/{id}", properties.realm(), userId)
                    .headers(headers -> headers.setBearerAuth(accessToken()))
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            // Already gone: deleting is idempotent.
        } catch (RestClientException e) {
            throw new KeycloakUnavailableException("delete user", e);
        }
    }

    @Override
    public String createMemberWithTemporaryPassword(String organizationId, String email, String temporaryPassword) {
        String token = fetchAccessToken("create member");
        if (userExists(token, email)) {
            throw new KeycloakUserAlreadyExistsException();
        }
        String userId = createUser(token, email, temporaryPassword);
        try {
            restClient.post()
                    .uri("/admin/realms/{realm}/organizations/{id}/members", properties.realm(), organizationId)
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(userId)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            deleteUserQuietly(token, userId);
            throw new KeycloakUnavailableException("add organization member", e);
        }
        return userId;
    }

    private boolean userExists(String token, String email) {
        try {
            List<?> users = restClient.get()
                    .uri("/admin/realms/{realm}/users?email={email}&exact=true", properties.realm(), email)
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .body(List.class);
            return users != null && !users.isEmpty();
        } catch (RestClientException e) {
            throw new KeycloakUnavailableException("look up user", e);
        }
    }

    private String createUser(String token, String email, String temporaryPassword) {
        Map<String, Object> user = Map.of(
                "username", email,
                "email", email,
                "enabled", true,
                "credentials", List.of(Map.of("type", "password", "value", temporaryPassword, "temporary", true)));
        try {
            ResponseEntity<Void> response = restClient.post()
                    .uri("/admin/realms/{realm}/users", properties.realm())
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(user)
                    .retrieve()
                    .toBodilessEntity();
            return idFromLocation(response, "create user");
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.CONFLICT) {
                throw new KeycloakUserAlreadyExistsException();
            }
            throw new KeycloakUnavailableException("create user", e);
        } catch (RestClientException e) {
            throw new KeycloakUnavailableException("create user", e);
        }
    }

    private void deleteUserQuietly(String token, String userId) {
        try {
            restClient.delete()
                    .uri("/admin/realms/{realm}/users/{id}", properties.realm(), userId)
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ignored) {
            // Best effort: the caller already reports the original failure.
        }
    }

    private String accessToken() {
        return fetchAccessToken("authenticate");
    }

    private String fetchAccessToken(String operation) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", properties.clientId());
        form.add("client_secret", properties.clientSecret());
        try {
            Map<?, ?> body = restClient.post()
                    .uri("/realms/{realm}/protocol/openid-connect/token", properties.realm())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(Map.class);
            if (body == null || !(body.get("access_token") instanceof String token)) {
                throw new KeycloakUnavailableException(operation, new IllegalStateException("No access token"));
            }
            return token;
        } catch (RestClientException e) {
            throw new KeycloakUnavailableException(operation, e);
        }
    }

    private static String idFromLocation(ResponseEntity<Void> response, String operation) {
        URI location = response.getHeaders().getLocation();
        if (location == null || location.getPath() == null) {
            throw new KeycloakUnavailableException(operation, new IllegalStateException("No Location header"));
        }
        String path = location.getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }
}
