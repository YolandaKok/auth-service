package io.github.yolandakok.authservice.authz.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

class CreateTenantRequestValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void acceptsANameAndAnEmail() {
        assertThat(validator.validate(new CreateTenantRequest("Acme", "dana@acme.test"))).isEmpty();
    }

    @Test
    void rejectsABlankName() {
        assertThat(validator.validate(new CreateTenantRequest("  ", "dana@acme.test"))).hasSize(1);
    }

    @Test
    void rejectsATooLongName() {
        assertThat(validator.validate(new CreateTenantRequest("x".repeat(201), "dana@acme.test"))).hasSize(1);
    }

    @Test
    void rejectsAMalformedEmail() {
        assertThat(validator.validate(new CreateTenantRequest("Acme", "not-an-email"))).hasSize(1);
    }

    @Test
    void rejectsAMissingEmail() {
        assertThat(validator.validate(new CreateTenantRequest("Acme", null))).hasSize(1);
    }

    @Test
    void rejectsControlCharactersInTheName() {
        assertThat(validator.validate(new CreateTenantRequest("Acme\nFAKE log line", "dana@acme.test"))).hasSize(1);
    }
}
