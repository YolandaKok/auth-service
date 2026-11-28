package io.github.yolandakok.authservice.authz.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Creates a tenant with its initial Tenant Admin. Carries no tenant identifier: the tenant is the one being created.
 */
public record CreateTenantRequest(
        @NotBlank @Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*", message = "must not contain control characters")
        String name,
        @NotBlank @Email @Size(max = 320) String adminEmail) {
}
