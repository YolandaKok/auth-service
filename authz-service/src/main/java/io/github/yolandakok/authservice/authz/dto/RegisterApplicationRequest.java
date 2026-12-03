package io.github.yolandakok.authservice.authz.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Registers an application. The key is lowercase and is never normalized: an uppercase key is rejected, not lowercased.
 */
public record RegisterApplicationRequest(
        // Lowercase letters, digits and hyphens, with no leading, trailing or doubled hyphen. Lookaheads instead of a
        // repeated group, because a repeated group recurses once per repetition and can overflow the stack on long input.
        @NotBlank @Size(max = 64) @Pattern(regexp = "(?!-)(?!.*--)[a-z0-9-]+(?<!-)",
                message = "must be lowercase letters and digits, optionally separated by single hyphens")
        String key,
        @NotBlank @Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*", message = "must not contain control characters")
        String name,
        @NotBlank @Size(max = 255) @Pattern(regexp = "[^\\s\\p{Cntrl}]*",
                message = "must not contain whitespace or control characters")
        String clientId) {
}
