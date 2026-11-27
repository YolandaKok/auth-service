package io.github.yolandakok.authservice.authz.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.yolandakok.authservice.authz.exception.KeycloakUnavailableException;
import io.github.yolandakok.authservice.authz.exception.KeycloakUserAlreadyExistsException;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs {@link RestKeycloakClient} against a real Keycloak that imports the same realm file the Compose stack uses.
 * Secrets are generated per run.
 */
@Testcontainers
@SuppressWarnings("unchecked")
class KeycloakClientIntegrationTest {

    private static final String REALM = "authservice";
    private static final String CLIENT_ID = "authz-service";
    private static final String CLIENT_SECRET = UUID.randomUUID().toString();
    private static final String PLATFORM_ADMIN_PASSWORD = UUID.randomUUID().toString();

    @Container
    static final GenericContainer<?> KEYCLOAK = new GenericContainer<>("quay.io/keycloak/keycloak:26.8.2")
            .withEnv("AUTHZ_SERVICE_CLIENT_SECRET", CLIENT_SECRET)
            .withEnv("PLATFORM_ADMIN_PASSWORD", PLATFORM_ADMIN_PASSWORD)
            // Copied, not bind-mounted, so it also works when the build itself runs inside Docker.
            .withCopyFileToContainer(
                    MountableFile.forHostPath("../deploy/keycloak/authservice-realm.json"),
                    "/opt/keycloak/data/import/authservice-realm.json")
            .withCommand("start-dev", "--import-realm")
            .withExposedPorts(8080)
            .waitingFor(Wait.forHttp("/realms/" + REALM).forPort(8080).withStartupTimeout(Duration.ofMinutes(3)));

    private final String baseUrl = "http://" + KEYCLOAK.getHost() + ":" + KEYCLOAK.getMappedPort(8080);
    private final RestKeycloakClient client = clientFor(baseUrl, CLIENT_SECRET);
    private final RestClient admin = RestClient.builder().baseUrl(baseUrl).build();

    @Test
    void createsOrganization() {
        String alias = uniqueAlias();

        String organizationId = client.createOrganization(alias, "Org " + alias);

        Map<?, ?> organization = adminGet("/admin/realms/" + REALM + "/organizations/" + organizationId, Map.class);
        assertThat(organization.get("alias")).isEqualTo(alias);
    }

    @Test
    void createsMemberWithTemporaryPasswordInThatOrganizationOnly() {
        String organizationId = client.createOrganization(uniqueAlias(), "Org with member");
        String otherOrganizationId = client.createOrganization(uniqueAlias(), "Other org");
        String email = uniqueEmail();

        String subject = client.createMemberWithTemporaryPassword(organizationId, email, "Temp-" + UUID.randomUUID());

        List<?> members = adminGet("/admin/realms/" + REALM + "/organizations/" + organizationId + "/members", List.class);
        assertThat(members).extracting(member -> (Object) ((Map<?, ?>) member).get("id")).containsExactly((Object) subject);
        List<?> otherMembers =
                adminGet("/admin/realms/" + REALM + "/organizations/" + otherOrganizationId + "/members", List.class);
        assertThat(otherMembers).isEmpty();
        Map<?, ?> user = adminGet("/admin/realms/" + REALM + "/users/" + subject, Map.class);
        assertThat(user.get("email")).isEqualTo(email);
        assertThat((List<Object>) user.get("requiredActions")).contains("UPDATE_PASSWORD");
    }

    @Test
    void refusesAnExistingUserAndCreatesNothing() {
        String firstOrganizationId = client.createOrganization(uniqueAlias(), "First org");
        String secondOrganizationId = client.createOrganization(uniqueAlias(), "Second org");
        String email = uniqueEmail();
        client.createMemberWithTemporaryPassword(firstOrganizationId, email, "Temp-" + UUID.randomUUID());

        assertThatThrownBy(() -> client.createMemberWithTemporaryPassword(
                        secondOrganizationId, email, "Temp-" + UUID.randomUUID()))
                .isInstanceOf(KeycloakUserAlreadyExistsException.class);

        List<?> secondMembers =
                adminGet("/admin/realms/" + REALM + "/organizations/" + secondOrganizationId + "/members", List.class);
        assertThat(secondMembers).isEmpty();
        List<?> users = adminGet("/admin/realms/" + REALM + "/users?email=" + email + "&exact=true", List.class);
        assertThat(users).hasSize(1);
    }

    @Test
    void deletesAnOrganizationAndIgnoresAnUnknownOne() {
        String organizationId = client.createOrganization(uniqueAlias(), "Org to delete");

        client.deleteOrganization(organizationId);

        assertThatThrownBy(() -> adminGet("/admin/realms/" + REALM + "/organizations/" + organizationId, Map.class))
                .isInstanceOf(HttpClientErrorException.NotFound.class);
        assertThatCode(() -> client.deleteOrganization(organizationId)).doesNotThrowAnyException();
    }

    @Test
    void deletesAUserAndIgnoresAnUnknownOne() {
        String organizationId = client.createOrganization(uniqueAlias(), "Org for user delete");
        String subject = client.createMemberWithTemporaryPassword(organizationId, uniqueEmail(), "Temp-" + UUID.randomUUID());

        client.deleteUser(subject);

        assertThatThrownBy(() -> adminGet("/admin/realms/" + REALM + "/users/" + subject, Map.class))
                .isInstanceOf(HttpClientErrorException.NotFound.class);
        assertThatCode(() -> client.deleteUser(subject)).doesNotThrowAnyException();
    }

    @Test
    void reportsKeycloakFailuresWithoutKeycloakText() {
        RestKeycloakClient wrongSecret = clientFor(baseUrl, "wrong-" + UUID.randomUUID());
        RestKeycloakClient unreachable = clientFor("http://localhost:1", CLIENT_SECRET);

        assertThatThrownBy(() -> wrongSecret.createOrganization(uniqueAlias(), "x"))
                .isInstanceOf(KeycloakUnavailableException.class)
                .hasMessage("Keycloak operation failed: authenticate");
        assertThatThrownBy(() -> unreachable.deleteOrganization(UUID.randomUUID().toString()))
                .isInstanceOf(KeycloakUnavailableException.class);
    }

    @Test
    void importedRealmGivesThePlatformAdminItsRole() throws Exception {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", "auth-service-api");
        form.add("username", "platform-admin");
        form.add("password", PLATFORM_ADMIN_PASSWORD);

        Map<?, ?> tokenResponse = admin.post()
                .uri("/realms/" + REALM + "/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map.class);

        String accessToken = (String) tokenResponse.get("access_token");
        byte[] payload = Base64.getUrlDecoder().decode(accessToken.split("\\.")[1]);
        Map<?, ?> claims = JsonMapper.builder().build().readValue(payload, Map.class);
        Map<?, ?> realmAccess = (Map<?, ?>) claims.get("realm_access");
        assertThat((List<Object>) realmAccess.get("roles")).contains("platform-admin");
    }

    private static RestKeycloakClient clientFor(String baseUrl, String secret) {
        KeycloakProperties properties = new KeycloakProperties(
                baseUrl, REALM, CLIENT_ID, secret, Duration.ofSeconds(5), Duration.ofSeconds(10));
        return new RestKeycloakClient(properties, RestClient.builder());
    }

    private <T> T adminGet(String path, Class<T> type) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", CLIENT_ID);
        form.add("client_secret", CLIENT_SECRET);
        Map<?, ?> token = admin.post()
                .uri("/realms/" + REALM + "/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map.class);
        return admin.get()
                .uri(path)
                .headers(headers -> headers.setBearerAuth((String) token.get("access_token")))
                .retrieve()
                .body(type);
    }

    private static String uniqueAlias() {
        return "org-" + UUID.randomUUID();
    }

    private static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.test";
    }
}
