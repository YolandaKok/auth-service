package io.github.yolandakok.authservice.authz.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TemporaryPasswordGeneratorTest {

    private final TemporaryPasswordGenerator generator = new TemporaryPasswordGenerator();

    @Test
    void generatesAUrlSafePasswordOf24Characters() {
        assertThat(generator.generate()).hasSize(24).matches("[A-Za-z0-9_-]+");
    }

    @Test
    void generatesADifferentPasswordEachTime() {
        assertThat(generator.generate()).isNotEqualTo(generator.generate());
    }
}
