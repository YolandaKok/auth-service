package io.github.yolandakok.authservice.smoke;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import java.util.Map;

/**
 * Tokens from the imported Keycloak realm, shared by the smoke tests.
 */
final class SmokeTokens {

    private SmokeTokens() {
    }

    static String platformAdminToken() {
        return token(Map.of(
                "grant_type", "password",
                "client_id", "auth-service-api",
                "username", "platform-admin",
                "password", SmokeEnvironment.require("PLATFORM_ADMIN_PASSWORD")));
    }

    static String serviceAccountToken() {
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

    /** An access token of a tenant user, requested with the organization scope so that it carries the claim. */
    static String userToken(String email, String password) {
        return token(Map.of(
                "grant_type", "password",
                "client_id", "auth-service-api",
                "username", email,
                "password", password,
                "scope", "openid organization"));
    }
}
