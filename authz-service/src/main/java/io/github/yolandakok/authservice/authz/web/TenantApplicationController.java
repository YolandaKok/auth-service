package io.github.yolandakok.authservice.authz.web;

import io.github.yolandakok.authservice.authz.config.OpenApiConfig;
import io.github.yolandakok.authservice.authz.service.TenantApplicationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.AllArgsConstructor;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/platform/tenants/{tenantId}/applications/{applicationKey}")
@Tag(name = "Platform tenant applications", description = "Which applications a tenant may use, for the Platform Admin")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@AllArgsConstructor
public class TenantApplicationController {

    private static final String PROBLEM_JSON = "application/problem+json";

    private final TenantApplicationService tenantApplicationService;

    @PutMapping
    @Operation(summary = "Enable an application for a tenant",
            description = "Lets the tenant use the registered application. Enabling again changes nothing. Requires "
                    + "the platform-admin role.")
    @ApiResponse(responseCode = "204", description = "The application is enabled for the tenant")
    @ApiResponse(responseCode = "400", description = "The tenant id is not a valid UUID",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Missing or invalid token",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The caller is not a Platform Admin",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "The tenant or the application does not exist",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<Void> enable(
            @Parameter(description = "Id of the tenant") @PathVariable UUID tenantId,
            @Parameter(description = "Key of the registered application") @PathVariable String applicationKey) {
        tenantApplicationService.enable(tenantId, applicationKey);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    @Operation(summary = "Disable an application for a tenant",
            description = "Removes the tenant's access to the application. The roles, assignments and permissions the "
                    + "tenant stored for it are kept for when it is enabled again. Disabling an application that is "
                    + "not enabled changes nothing. Requires the platform-admin role.")
    @ApiResponse(responseCode = "204", description = "The application is not enabled for the tenant")
    @ApiResponse(responseCode = "400", description = "The tenant id is not a valid UUID",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Missing or invalid token",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The caller is not a Platform Admin",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "The tenant or the application does not exist",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<Void> disable(
            @Parameter(description = "Id of the tenant") @PathVariable UUID tenantId,
            @Parameter(description = "Key of the registered application") @PathVariable String applicationKey) {
        tenantApplicationService.disable(tenantId, applicationKey);
        return ResponseEntity.noContent().build();
    }
}
