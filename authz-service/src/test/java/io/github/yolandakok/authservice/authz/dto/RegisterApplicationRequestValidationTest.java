package io.github.yolandakok.authservice.authz.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RegisterApplicationRequestValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private boolean valid(String key, String name, String clientId) {
        return validator.validate(new RegisterApplicationRequest(key, name, clientId)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"billing", "demo-app", "app2", "a", "a-b-c", "2fa", "a-1-b-2"})
    void acceptsLowercaseKeys(String key) {
        assertThat(valid(key, "Billing", "billing-client")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Billing", "BILLING", "demo app", "demo_app", "-demo", "demo-", "demo--app", "démo", "-", "--",
            "a\nb", ""})
    void rejectsKeysThatAreNotLowercaseSlugs(String key) {
        assertThat(valid(key, "Billing", "billing-client")).isFalse();
    }

    @Test
    void rejectsAMissingKeyNameOrClientId() {
        assertThat(valid(null, "Billing", "billing-client")).isFalse();
        assertThat(valid("billing", null, "billing-client")).isFalse();
        assertThat(valid("billing", "Billing", null)).isFalse();
        assertThat(valid("billing", "  ", "billing-client")).isFalse();
        assertThat(valid("billing", "Billing", "  ")).isFalse();
    }

    @Test
    void limitsTheLengths() {
        assertThat(valid("a".repeat(64), "Billing", "billing-client")).isTrue();
        assertThat(valid("a".repeat(65), "Billing", "billing-client")).isFalse();
        assertThat(valid("billing", "x".repeat(200), "billing-client")).isTrue();
        assertThat(valid("billing", "x".repeat(201), "billing-client")).isFalse();
        assertThat(valid("billing", "Billing", "c".repeat(255))).isTrue();
        assertThat(valid("billing", "Billing", "c".repeat(256))).isFalse();
    }

    @Test
    void rejectsControlCharactersInTheNameAndWhitespaceInTheClientId() {
        assertThat(valid("billing", "Billing\nFAKE log line", "billing-client")).isFalse();
        assertThat(valid("billing", "Billing", "billing client")).isFalse();
        assertThat(valid("billing", "Billing", "billing\tclient")).isFalse();
    }

    @Test
    void aVeryLongKeyIsRejectedWithoutOverflowingTheStack() {
        String huge = "a-".repeat(200_000) + "a";

        assertThat(validator.validate(new RegisterApplicationRequest(huge, "Billing", "billing-client"))).isNotEmpty();
    }
}
