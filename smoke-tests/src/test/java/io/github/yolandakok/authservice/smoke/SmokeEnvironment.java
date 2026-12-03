package io.github.yolandakok.authservice.smoke;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reads the environment the smoke tests need. No variable has a default, so a missing one fails with its name.
 */
final class SmokeEnvironment {

    private SmokeEnvironment() {
    }

    static String require(String name) {
        String value = System.getenv(name);
        assertThat(value).as("Environment variable %s must be set to run the smoke tests", name).isNotBlank();
        return value;
    }

    /** Base URL of the running authz-service. */
    static String authzServiceUrl() {
        return require("SMOKE_BASE_URL");
    }

    /** Base URL of the running admin UI; it must use localhost, which the Keycloak client allows as redirect URI. */
    static String uiUrl() {
        return require("SMOKE_UI_URL");
    }

    /** Base URL of the running Keycloak. */
    static String keycloakUrl() {
        return require("SMOKE_KEYCLOAK_URL");
    }
}
