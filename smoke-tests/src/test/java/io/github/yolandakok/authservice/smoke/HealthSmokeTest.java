package io.github.yolandakok.authservice.smoke;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import org.junit.jupiter.api.Test;

class HealthSmokeTest {

    @Test
    void authzServiceReportsUp() {
        given().baseUri(SmokeEnvironment.authzServiceUrl())
                .when().get("/actuator/health")
                .then().statusCode(200)
                .body("status", equalTo("UP"));
    }
}
