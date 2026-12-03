package io.github.yolandakok.authservice.smoke;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.notNullValue;

import io.restassured.http.ContentType;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Smoke tests of {@code POST /api/platform/applications} against the running stack, with tokens from the imported realm.
 */
class RegisterApplicationSmokeTest {

    private static final String ENDPOINT = "/api/platform/applications";

    @Test
    void aPlatformAdminRegistersAnApplicationAndDuplicatesAreConflicts() {
        String suffix = UUID.randomUUID().toString();
        String key = "smoke-" + suffix;
        String clientId = "smoke-client-" + suffix;
        String platformAdmin = SmokeTokens.platformAdminToken();

        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(platformAdmin)
                .contentType(ContentType.JSON)
                .body(applicationJson(key, "Smoke " + suffix, clientId))
                .when().post(ENDPOINT)
                .then().statusCode(201)
                .body("id", notNullValue())
                .body("key", equalTo(key))
                .body("name", equalTo("Smoke " + suffix))
                .body("clientId", equalTo(clientId));

        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(platformAdmin)
                .contentType(ContentType.JSON)
                .body(applicationJson(key, "Other", "other-client-" + suffix))
                .when().post(ENDPOINT)
                .then().statusCode(409)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(409));

        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(platformAdmin)
                .contentType(ContentType.JSON)
                .body(applicationJson("other-" + suffix, "Other", clientId))
                .when().post(ENDPOINT)
                .then().statusCode(409)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(409));
    }

    @Test
    void anUppercaseKeyIsABadRequest() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(SmokeTokens.platformAdminToken())
                .contentType(ContentType.JSON)
                .body(applicationJson("Billing", "Billing", "billing-client"))
                .when().post(ENDPOINT)
                .then().statusCode(400)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(400));
    }

    @Test
    void aRequestWithoutATokenIsUnauthorized() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .contentType(ContentType.JSON)
                .body(applicationJson("nope", "Nope", "nope-client"))
                .when().post(ENDPOINT)
                .then().statusCode(401)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(401));
    }

    @Test
    void aTokenWithoutThePlatformAdminRoleIsForbidden() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .auth().oauth2(SmokeTokens.serviceAccountToken())
                .contentType(ContentType.JSON)
                .body(applicationJson("nope", "Nope", "nope-client"))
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
    private static String applicationJson(String key, String name, String clientId) {
        return "{\"key\":\"" + key + "\",\"name\":\"" + name + "\",\"clientId\":\"" + clientId + "\"}";
    }
}
