package io.github.yolandakok.authservice.authz.web;

import io.github.yolandakok.authservice.authz.config.OpenApiConfig;
import io.github.yolandakok.authservice.authz.dto.CreateTenantRequest;
import io.github.yolandakok.authservice.authz.dto.CreatedTenantResponse;
import io.github.yolandakok.authservice.authz.service.TenantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/platform/tenants")
@Tag(name = "Platform tenants", description = "Tenant provisioning for the Platform Admin")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
public class TenantController {

    private static final String PROBLEM_JSON = "application/problem+json";

    private final TenantService tenantService;

    public TenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @PostMapping
    @Operation(summary = "Create a tenant with its initial Tenant Admin",
            description = "Creates the tenant, its Keycloak organization and its first Tenant Admin with a temporary "
                    + "password. The password is returned once and never stored. Requires the platform-admin role.")
    @ApiResponse(responseCode = "201", description = "Tenant created")
    @ApiResponse(responseCode = "400", description = "Invalid request",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Missing or invalid token",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The caller is not a Platform Admin",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The tenant name or the admin email is already in use",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "502", description = "The identity provider could not complete the request",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<CreatedTenantResponse> createTenant(@Valid @RequestBody CreateTenantRequest request) {
        CreatedTenantResponse created = tenantService.createTenant(request);
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(created);
    }

    @PostMapping("/{tenantId}/disable")
    @Operation(summary = "Disable a tenant",
            description = "Marks the tenant disabled and disables its Keycloak organization and users, so that nobody "
                    + "in it can authenticate. Other tenants are unaffected. Repeating the call is safe. Requires the "
                    + "platform-admin role.")
    @ApiResponse(responseCode = "204", description = "Tenant disabled")
    @ApiResponse(responseCode = "400", description = "The tenant id is not a valid UUID",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Missing or invalid token",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The caller is not a Platform Admin",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "The tenant does not exist",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "502", description = "The identity provider could not complete the request",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<Void> disableTenant(
            @Parameter(description = "Id of the tenant to disable") @PathVariable UUID tenantId) {
        tenantService.disableTenant(tenantId);
        return ResponseEntity.noContent().build();
    }
}
