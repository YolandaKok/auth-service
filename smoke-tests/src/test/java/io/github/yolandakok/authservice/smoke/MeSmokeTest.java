package io.github.yolandakok.authservice.smoke;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;

import io.restassured.http.ContentType;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Smoke tests of {@code GET /api/me} against the running stack, with real tokens of tenant users that carry the
 * organization claim.
 */
class MeSmokeTest {

    private static final String ME = "/api/me";

    @Test
    void aTenantUserSeesItsOwnTenantAndIgnoresSelectors() {
        String platformAdmin = SmokeTokens.platformAdminToken();
        String password = "Pw-" + UUID.randomUUID();
        String acmeEmail = "smoke-" + UUID.randomUUID() + "@example.test";
        String globexEmail = "smoke-" + UUID.randomUUID() + "@example.test";
        String acmeId = SmokeTenants.createTenant(platformAdmin, acmeEmail);
        String globexId = SmokeTenants.createTenant(platformAdmin, globexEmail);
        SmokeTenants.makeLoginReady(acmeEmail, password);
        SmokeTenants.makeLoginReady(globexEmail, password);

        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(SmokeTokens.userToken(acmeEmail, password))
                .queryParam("tenantId", globexId)
                .when().get(ME)
                .then().statusCode(200)
                .body("tenantId", equalTo(acmeId))
                .body("tenantAdmin", equalTo(true));
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(SmokeTokens.userToken(globexEmail, password))
                .when().get(ME)
                .then().statusCode(200)
                .body("tenantId", equalTo(globexId));
    }

    @Test
    void aDisabledTenantIsDeniedEvenWithAnUnexpiredToken() {
        String platformAdmin = SmokeTokens.platformAdminToken();
        String password = "Pw-" + UUID.randomUUID();
        String email = "smoke-" + UUID.randomUUID() + "@example.test";
        String tenantId = SmokeTenants.createTenant(platformAdmin, email);
        SmokeTenants.makeLoginReady(email, password);
        String token = SmokeTokens.userToken(email, password);
        given().baseUri(SmokeEnvironment.authzServiceUrl()).auth().oauth2(token)
                .when().get(ME).then().statusCode(200);

        given().baseUri(SmokeEnvironment.authzServiceUrl()).auth().oauth2(platformAdmin)
                .when().post("/api/platform/tenants/" + tenantId + "/disable").then().statusCode(204);

        given().baseUri(SmokeEnvironment.authzServiceUrl()).auth().oauth2(token)
                .when().get(ME)
                .then().statusCode(403)
                .contentType(containsString("application/problem+json"));
    }

    @Test
    void aPlatformAdminTokenHasNoTenant() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(SmokeTokens.platformAdminToken())
                .when().get(ME)
                .then().statusCode(403)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(403));
    }

    @Test
    void aRequestWithoutATokenIsUnauthorized() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .when().get(ME)
                .then().statusCode(401)
                .contentType(containsString("application/problem+json"));
    }

    @Test
    void theApiDocsListTheEndpoint() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .when().get("/v3/api-docs")
                .then().statusCode(200)
                .body("paths", hasKey(ME));
    }
}
