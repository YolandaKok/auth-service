package io.github.yolandakok.authservice.smoke;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;

import io.restassured.http.ContentType;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Smoke tests of {@code PUT} and {@code DELETE /api/platform/tenants/{tenantId}/applications/{applicationKey}} against
 * the running stack, with tokens from the imported realm.
 */
class EnableApplicationSmokeTest {

    private static final String PATH = "/api/platform/tenants/{tenantId}/applications/{applicationKey}";

    @Test
    void aPlatformAdminEnablesAndDisablesAnApplicationForATenantAndRepeatingIsSafe() {
        String platformAdmin = SmokeTokens.platformAdminToken();
        String tenantId = SmokeTenants.createTenant(platformAdmin, "smoke-" + UUID.randomUUID() + "@example.test");
        String key = registerApplication(platformAdmin);

        for (int i = 0; i < 2; i++) {
            given().baseUri(SmokeEnvironment.authzServiceUrl()).auth().oauth2(platformAdmin)
                    .when().put(PATH, tenantId, key)
                    .then().statusCode(204);
        }
        for (int i = 0; i < 2; i++) {
            given().baseUri(SmokeEnvironment.authzServiceUrl()).auth().oauth2(platformAdmin)
                    .when().delete(PATH, tenantId, key)
                    .then().statusCode(204);
        }
    }

    @Test
    void anUnknownTenantOrApplicationIsNotFound() {
        String platformAdmin = SmokeTokens.platformAdminToken();
        String tenantId = SmokeTenants.createTenant(platformAdmin, "smoke-" + UUID.randomUUID() + "@example.test");
        String key = registerApplication(platformAdmin);

        given().baseUri(SmokeEnvironment.authzServiceUrl()).auth().oauth2(platformAdmin)
                .when().put(PATH, UUID.randomUUID().toString(), key)
                .then().statusCode(404)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(404));
        given().baseUri(SmokeEnvironment.authzServiceUrl()).auth().oauth2(platformAdmin)
                .when().put(PATH, tenantId, "no-such-" + UUID.randomUUID())
                .then().statusCode(404)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(404));
    }

    @Test
    void aRequestWithoutATokenIsUnauthorized() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .when().put(PATH, UUID.randomUUID().toString(), "billing")
                .then().statusCode(401)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(401));
    }

    @Test
    void aTokenWithoutThePlatformAdminRoleIsForbidden() {
        given().baseUri(SmokeEnvironment.authzServiceUrl()).auth().oauth2(SmokeTokens.serviceAccountToken())
                .when().put(PATH, UUID.randomUUID().toString(), "billing")
                .then().statusCode(403)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(403));
    }

    @Test
    void theApiDocsListTheEndpoints() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .when().get("/v3/api-docs")
                .then().statusCode(200)
                .body("paths", hasKey("/api/platform/tenants/{tenantId}/applications/{applicationKey}"));
    }

    private static String registerApplication(String platformAdmin) {
        String suffix = UUID.randomUUID().toString();
        String key = "smoke-" + suffix;
        given().baseUri(SmokeEnvironment.authzServiceUrl()).auth().oauth2(platformAdmin)
                .contentType(ContentType.JSON)
                .body("{\"key\":\"" + key + "\",\"name\":\"Smoke " + suffix + "\",\"clientId\":\"smoke-client-" + suffix + "\"}")
                .when().post("/api/platform/applications")
                .then().statusCode(201);
        return key;
    }
}
