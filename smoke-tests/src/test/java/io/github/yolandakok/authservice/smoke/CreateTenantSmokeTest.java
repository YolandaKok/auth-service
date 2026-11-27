package io.github.yolandakok.authservice.smoke;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.notNullValue;

import io.restassured.http.ContentType;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Smoke tests of {@code POST /api/platform/tenants} against the running stack, with tokens from the imported realm.
 */
class CreateTenantSmokeTest {

    private static final String ENDPOINT = "/api/platform/tenants";

    @Test
    void aPlatformAdminCreatesATenant() {
        String suffix = UUID.randomUUID().toString();

        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(platformAdminToken())
                .contentType(ContentType.JSON)
                .body(tenantJson("smoke-" + suffix, "smoke-" + suffix + "@example.test"))
                .when().post(ENDPOINT)
                .then().statusCode(201)
                .header("Cache-Control", containsString("no-store"))
                .body("id", notNullValue())
                .body("name", equalTo("smoke-" + suffix))
                .body("temporaryPassword", notNullValue());
    }

    @Test
    void aRequestWithoutATokenIsUnauthorized() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .contentType(ContentType.JSON)
                .body(tenantJson("smoke-nope", "nope@example.test"))
                .when().post(ENDPOINT)
                .then().statusCode(401)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(401));
    }

    @Test
    void aTokenWithoutThePlatformAdminRoleIsForbidden() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(serviceAccountToken())
                .contentType(ContentType.JSON)
                .body(tenantJson("smoke-nope", "nope@example.test"))
                .when().post(ENDPOINT)
                .then().statusCode(403)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(403));
    }

    @Test
    void theApiDocsListTheEndpoint() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .when().get("/v3/api-docs")
                .then().statusCode(200)
                .body("paths", hasKey(ENDPOINT));
    }

    // A literal body keeps the smoke tests free of a JSON library.
    private static String tenantJson(String name, String adminEmail) {
        return "{\"name\":\"" + name + "\",\"adminEmail\":\"" + adminEmail + "\"}";
    }

    private static String platformAdminToken() {
        return token(Map.of(
                "grant_type", "password",
                "client_id", "auth-service-api",
                "username", "platform-admin",
                "password", SmokeEnvironment.require("PLATFORM_ADMIN_PASSWORD")));
    }

    private static String serviceAccountToken() {
        return token(Map.of(
                "grant_type", "client_credentials",
                "client_id", "authz-service",
                "client_secret", SmokeEnvironment.require("AUTHZ_SERVICE_CLIENT_SECRET")));
    }

    private static String token(Map<String, String> form) {
        return given().baseUri(SmokeEnvironment.keycloakUrl())
                .contentType(ContentType.URLENC)
                .formParams(form)
                .when().post("/realms/authservice/protocol/openid-connect/token")
                .then().statusCode(200)
                .extract().path("access_token");
    }
}
