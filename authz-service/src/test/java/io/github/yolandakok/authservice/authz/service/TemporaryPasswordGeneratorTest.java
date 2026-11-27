package io.github.yolandakok.authservice.authz.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TemporaryPasswordGeneratorTest {

    private final TemporaryPasswordGenerator generator = new TemporaryPasswordGenerator();

    @Test
    void generatesAnAlphanumericPasswordOfTheFixedLength() {
        assertThat(generator.generate()).hasSize(TemporaryPasswordGenerator.LENGTH).matches("[A-Za-z0-9]+");
    }

    @Test
    void generatesADifferentPasswordEachTime() {
        assertThat(generator.generate()).isNotEqualTo(generator.generate());
    }
}
