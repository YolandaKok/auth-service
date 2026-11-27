package io.github.yolandakok.authservice.smoke;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

import org.junit.jupiter.api.Test;

class HealthSmokeTest {

    private static final String BASE_URL_VARIABLE = "SMOKE_BASE_URL";

    @Test
    void authzServiceReportsUp() {
        String baseUrl = System.getenv(BASE_URL_VARIABLE);
        assertThat(baseUrl)
                .as("Environment variable %s must point at the running authz-service", BASE_URL_VARIABLE)
                .isNotBlank();

        given().baseUri(baseUrl)
                .when().get("/actuator/health")
                .then().statusCode(200)
                .body("status", equalTo("UP"));
    }
}
