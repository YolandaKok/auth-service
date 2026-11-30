package io.github.yolandakok.authservice.smoke;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import java.util.UUID;

/**
 * Helpers that create tenants and make their admins able to log in, shared by the smoke tests.
 */
final class SmokeTenants {

    private static final String TENANTS = "/api/platform/tenants";

    private SmokeTenants() {
    }

    static String createTenant(String platformAdminToken, String adminEmail) {
        return given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(platformAdminToken)
                .contentType(ContentType.JSON)
                .body("{\"name\":\"smoke-" + UUID.randomUUID() + "\",\"adminEmail\":\"" + adminEmail + "\"}")
                .when().post(TENANTS)
                .then().statusCode(201)
                .extract().path("id");
    }

    /** Gives the tenant admin a permanent password and a complete profile so that a password login can succeed. */
    static void makeLoginReady(String email, String password) {
        String token = SmokeTokens.serviceAccountToken();
        String userId = given().baseUri(SmokeEnvironment.keycloakUrl())
                .auth().oauth2(token)
                .queryParam("email", email).queryParam("exact", true)
                .when().get("/admin/realms/authservice/users")
                .then().statusCode(200)
                .extract().path("[0].id");
        given().baseUri(SmokeEnvironment.keycloakUrl())
                .auth().oauth2(token)
                .contentType(ContentType.JSON)
                .body("{\"firstName\":\"Smoke\",\"lastName\":\"User\",\"emailVerified\":true,\"requiredActions\":[]}")
                .when().put("/admin/realms/authservice/users/" + userId)
                .then().statusCode(204);
        given().baseUri(SmokeEnvironment.keycloakUrl())
                .auth().oauth2(token)
                .contentType(ContentType.JSON)
                .body("{\"type\":\"password\",\"value\":\"" + password + "\",\"temporary\":false}")
                .when().put("/admin/realms/authservice/users/" + userId + "/reset-password")
                .then().statusCode(204);
    }
}
