package io.github.yolandakok.authservice.authz.dto;

import java.util.UUID;

/**
 * Who the caller is, as resolved from the token: the tenant, the subject and whether the user is a Tenant Admin.
 */
public record MeResponse(UUID tenantId, String tenantName, String subject, boolean tenantAdmin) {
}
