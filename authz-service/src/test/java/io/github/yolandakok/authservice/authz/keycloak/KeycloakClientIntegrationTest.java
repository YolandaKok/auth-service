package io.github.yolandakok.authservice.authz.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.yolandakok.authservice.authz.exception.KeycloakUnavailableException;
import io.github.yolandakok.authservice.authz.exception.KeycloakUserAlreadyExistsException;
import io.github.yolandakok.authservice.authz.support.KeycloakTestSupport;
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
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs {@link RestKeycloakClient} against the shared real Keycloak of {@link KeycloakTestSupport}.
 */
@SuppressWarnings("unchecked")
class KeycloakClientIntegrationTest {

    private static final String REALM = KeycloakTestSupport.REALM;
    private static final String CLIENT_ID = KeycloakTestSupport.CLIENT_ID;
    private static final String CLIENT_SECRET = KeycloakTestSupport.CLIENT_SECRET;
    private static final String PLATFORM_ADMIN_PASSWORD = KeycloakTestSupport.PLATFORM_ADMIN_PASSWORD;

    private final String baseUrl = KeycloakTestSupport.baseUrl();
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
    void disablingAnOrganizationMarksItDisabledAndLeavesOthersAlone() {
        String disabledOrganizationId = client.createOrganization(uniqueAlias(), "Org to disable");
        String otherOrganizationId = client.createOrganization(uniqueAlias(), "Org left alone");

        client.disableOrganization(disabledOrganizationId);
        client.disableOrganization(disabledOrganizationId);

        Map<?, ?> organization =
                adminGet("/admin/realms/" + REALM + "/organizations/" + disabledOrganizationId, Map.class);
        assertThat(organization.get("enabled")).isEqualTo(false);
        assertThat(organization.get("alias")).isNotNull();
        Map<?, ?> otherOrganization =
                adminGet("/admin/realms/" + REALM + "/organizations/" + otherOrganizationId, Map.class);
        assertThat(otherOrganization.get("enabled")).isEqualTo(true);
    }

    /**
     * Finding of story 1.5: a disabled organization alone does not stop its members from getting a token, so the
     * members themselves are disabled. This test is a canary: if a newer Keycloak makes the first assertion fail, the
     * extra member disabling in {@code TenantService.disableTenant} may no longer be needed.
     */
    @Test
    void aDisabledOrganizationStillLetsItsMembersLogInUntilTheUsersAreDisabled() {
        String organizationId = client.createOrganization(uniqueAlias(), "Org with a member");
        String email = uniqueEmail();
        String otherEmail = uniqueEmail();
        String password = "Pw-" + UUID.randomUUID();
        String subject = client.createMemberWithTemporaryPassword(organizationId, email, "Tmp-1");
        String otherSubject = client.createMemberWithTemporaryPassword(
                client.createOrganization(uniqueAlias(), "Other org for login"), otherEmail, "Tmp-2");
        KeycloakTestSupport.makeLoginReady(subject, password);
        KeycloakTestSupport.makeLoginReady(otherSubject, password);

        client.disableOrganization(organizationId);
        assertThat(KeycloakTestSupport.passwordLoginStatus(email, password)).isEqualTo(200);

        client.disableUser(subject);
        client.disableUser(subject);

        assertThat(KeycloakTestSupport.passwordLoginError(email, password)).isEqualTo("invalid_grant");
        assertThat(KeycloakTestSupport.passwordLoginStatus(otherEmail, password)).isEqualTo(200);
    }

    @Test
    void listsTheMembersOfAnOrganizationAndNothingForAnUnknownOne() {
        String organizationId = client.createOrganization(uniqueAlias(), "Org with two members");
        String first = client.createMemberWithTemporaryPassword(organizationId, uniqueEmail(), "Tmp-1");
        String second = client.createMemberWithTemporaryPassword(organizationId, uniqueEmail(), "Tmp-2");

        assertThat(client.memberIds(organizationId)).containsExactlyInAnyOrder(first, second);
        assertThat(client.memberIds(UUID.randomUUID().toString())).isEmpty();
    }

    @Test
    void disablingAnUnknownUserIsANoOp() {
        assertThatCode(() -> client.disableUser(UUID.randomUUID().toString())).doesNotThrowAnyException();
    }

    @Test
    void disablingAnUnknownOrganizationIsANoOp() {
        assertThatCode(() -> client.disableOrganization(UUID.randomUUID().toString())).doesNotThrowAnyException();
    }

    @Test
    void reportsKeycloakFailuresWithoutKeycloakText() {
        RestKeycloakClient wrongSecret = clientFor(baseUrl, "wrong-" + UUID.randomUUID());
        RestKeycloakClient unreachable = clientFor("http://localhost:1", CLIENT_SECRET);

        assertThatThrownBy(() -> wrongSecret.createOrganization(uniqueAlias(), "x"))
                .isInstanceOf(KeycloakUnavailableException.class)
                .hasMessage("Keycloak operation failed: authenticate [" + CLIENT_ID + "]");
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
