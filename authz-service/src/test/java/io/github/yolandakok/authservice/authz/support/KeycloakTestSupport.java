package io.github.yolandakok.authservice.authz.support;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

/**
 * One real Keycloak 26.8.2 shared by all integration tests of the test JVM (started on first use, removed by
 * Testcontainers when the JVM ends). It imports the same realm file the Compose stack uses; secrets are generated
 * per run.
 */
public final class KeycloakTestSupport {

    public static final String REALM = "authservice";
    public static final String CLIENT_ID = "authz-service";
    public static final String CLIENT_SECRET = UUID.randomUUID().toString();
    public static final String PLATFORM_ADMIN_PASSWORD = UUID.randomUUID().toString();

    private static final GenericContainer<?> KEYCLOAK = new GenericContainer<>("quay.io/keycloak/keycloak:26.8.2")
            .withEnv("AUTHZ_SERVICE_CLIENT_SECRET", CLIENT_SECRET)
            .withEnv("PLATFORM_ADMIN_PASSWORD", PLATFORM_ADMIN_PASSWORD)
            // Copied, not bind-mounted, so it also works when the build itself runs inside Docker.
            .withCopyFileToContainer(
                    MountableFile.forHostPath("../deploy/keycloak/authservice-realm.json"),
                    "/opt/keycloak/data/import/authservice-realm.json")
            .withCommand("start-dev", "--import-realm")
            .withExposedPorts(8080)
            .waitingFor(Wait.forHttp("/realms/" + REALM).forPort(8080).withStartupTimeout(Duration.ofMinutes(3)));

    static {
        KEYCLOAK.start();
    }

    private KeycloakTestSupport() {
    }

    public static String baseUrl() {
        return "http://" + KEYCLOAK.getHost() + ":" + KEYCLOAK.getMappedPort(8080);
    }

    public static String issuerUri() {
        return baseUrl() + "/realms/" + REALM;
    }

    /** An access token of the built-in Platform Admin user. */
    public static String platformAdminToken() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", "auth-service-api");
        form.add("username", "platform-admin");
        form.add("password", PLATFORM_ADMIN_PASSWORD);
        return requestToken(form);
    }

    /** An access token of the authz-service service account, which has no platform-admin role. */
    public static String serviceAccountToken() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", CLIENT_ID);
        form.add("client_secret", CLIENT_SECRET);
        return requestToken(form);
    }

    /** An access token of the authz-service service account for calling the Admin API directly. */
    public static String adminApiToken() {
        return serviceAccountToken();
    }

    /** Gives a user a permanent password and a complete profile so that a password login can succeed. */
    public static void makeLoginReady(String userId, String password) {
        String token = adminApiToken();
        RestClient admin = RestClient.create(baseUrl());
        admin.put().uri("/admin/realms/" + REALM + "/users/" + userId)
                .headers(headers -> headers.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("firstName", "Test", "lastName", "User", "emailVerified", true,
                        "requiredActions", java.util.List.of()))
                .retrieve().toBodilessEntity();
        admin.put().uri("/admin/realms/" + REALM + "/users/" + userId + "/reset-password")
                .headers(headers -> headers.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("type", "password", "value", password, "temporary", false))
                .retrieve().toBodilessEntity();
    }

    /** The HTTP status of a password-grant token request that asks for the organization scope. */
    public static int passwordLoginStatus(String email, String password) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", "auth-service-api");
        form.add("username", email);
        form.add("password", password);
        form.add("scope", "openid organization");
        return RestClient.create(baseUrl()).post()
                .uri("/realms/" + REALM + "/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .exchange((request, response) -> response.getStatusCode().value());
    }

    /** An access token of a tenant user, requested with the organization scope so that it carries the claim. */
    public static String userToken(String email, String password) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", "auth-service-api");
        form.add("username", email);
        form.add("password", password);
        form.add("scope", "openid organization");
        return requestToken(form);
    }

    /** An access token of a tenant user requested without the organization scope, so it has no organization claim. */
    public static String userTokenWithoutOrganizationScope(String email, String password) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", "auth-service-api");
        form.add("username", email);
        form.add("password", password);
        return requestToken(form);
    }

    /** The OAuth error of a failed password login (for example {@code invalid_grant}), or null when it succeeded. */
    public static String passwordLoginError(String email, String password) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", "auth-service-api");
        form.add("username", email);
        form.add("password", password);
        form.add("scope", "openid organization");
        return RestClient.create(baseUrl()).post()
                .uri("/realms/" + REALM + "/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .exchange((request, response) -> response.getStatusCode().is2xxSuccessful()
                        ? null : (String) response.bodyTo(Map.class).get("error"));
    }

    private static String requestToken(MultiValueMap<String, String> form) {
        Map<?, ?> response = RestClient.create(baseUrl()).post()
                .uri("/realms/" + REALM + "/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map.class);
        return (String) response.get("access_token");
    }
}
