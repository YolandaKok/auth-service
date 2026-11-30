package io.github.yolandakok.authservice.smoke;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;

import io.restassured.http.ContentType;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Smoke tests of {@code POST /api/platform/tenants/{tenantId}/disable} against the running stack. The tenants'
 * admins are made able to log in through the Keycloak Admin API, which the smoke tests reach with the
 * authz-service service account.
 */
class DisableTenantSmokeTest {

    private static final String TENANTS = "/api/platform/tenants";
    private static final String REALM_PATH = "/realms/authservice/protocol/openid-connect/token";

    @Test
    void disablingATenantStopsItsUsersAndLeavesAnotherTenantAlone() {
        String platformAdmin = SmokeTokens.platformAdminToken();
        String password = "Pw-" + UUID.randomUUID();
        String acmeEmail = "smoke-" + UUID.randomUUID() + "@example.test";
        String globexEmail = "smoke-" + UUID.randomUUID() + "@example.test";
        String acmeId = SmokeTenants.createTenant(platformAdmin, acmeEmail);
        SmokeTenants.createTenant(platformAdmin, globexEmail);
        SmokeTenants.makeLoginReady(acmeEmail, password);
        SmokeTenants.makeLoginReady(globexEmail, password);
        assertThat(passwordLoginStatus(acmeEmail, password)).isEqualTo(200);

        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(platformAdmin)
                .when().post(TENANTS + "/" + acmeId + "/disable")
                .then().statusCode(204);

        assertThat(passwordLoginError(acmeEmail, password)).isEqualTo("invalid_grant");
        assertThat(passwordLoginStatus(globexEmail, password)).isEqualTo(200);
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(platformAdmin)
                .when().post(TENANTS + "/" + acmeId + "/disable")
                .then().statusCode(204);
    }

    @Test
    void disablingAnUnknownTenantIsNotFound() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(SmokeTokens.platformAdminToken())
                .when().post(TENANTS + "/" + UUID.randomUUID() + "/disable")
                .then().statusCode(404)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(404));
    }

    @Test
    void aRequestWithoutATokenIsUnauthorized() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .when().post(TENANTS + "/" + UUID.randomUUID() + "/disable")
                .then().statusCode(401)
                .contentType(containsString("application/problem+json"));
    }

    @Test
    void aTokenWithoutThePlatformAdminRoleIsForbidden() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(SmokeTokens.serviceAccountToken())
                .when().post(TENANTS + "/" + UUID.randomUUID() + "/disable")
                .then().statusCode(403)
                .contentType(containsString("application/problem+json"));
    }

    @Test
    void theApiDocsListTheEndpoint() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .when().get("/v3/api-docs")
                .then().statusCode(200)
                .body("paths", hasKey(TENANTS + "/{tenantId}/disable"));
    }

    private static String passwordLoginError(String email, String password) {
        return given().baseUri(SmokeEnvironment.keycloakUrl())
                .contentType(ContentType.URLENC)
                .formParams(Map.of(
                        "grant_type", "password",
                        "client_id", "auth-service-api",
                        "username", email,
                        "password", password,
                        "scope", "openid organization"))
                .when().post(REALM_PATH)
                .then().extract().path("error");
    }

    private static int passwordLoginStatus(String email, String password) {
        return given().baseUri(SmokeEnvironment.keycloakUrl())
                .contentType(ContentType.URLENC)
                .formParams(Map.of(
                        "grant_type", "password",
                        "client_id", "auth-service-api",
                        "username", email,
                        "password", password,
                        "scope", "openid organization"))
                .when().post(REALM_PATH)
                .then().extract().statusCode();
    }
}
