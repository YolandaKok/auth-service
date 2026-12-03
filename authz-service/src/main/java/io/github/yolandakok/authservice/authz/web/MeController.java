package io.github.yolandakok.authservice.authz.web;

import io.github.yolandakok.authservice.authz.config.OpenApiConfig;
import io.github.yolandakok.authservice.authz.dto.MeResponse;
import io.github.yolandakok.authservice.authz.service.TenantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
@Tag(name = "Current user", description = "Who the caller is, resolved from the token only")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
public class MeController {

    private static final String PROBLEM_JSON = "application/problem+json";

    private final TenantService tenantService;

    public MeController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @GetMapping
    @Operation(summary = "The caller's tenant and identity",
            description = "Returns the tenant, the subject and the Tenant Admin flag of the caller. Everything comes "
                    + "from the verified token (the organization claim and the subject): any tenant or user id sent "
                    + "with the request is ignored. The token must be requested with the organization scope.")
    @ApiResponse(responseCode = "200", description = "The caller")
    @ApiResponse(responseCode = "401", description = "Missing or invalid token",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403",
            description = "The token does not resolve to an active tenant and a known user",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public MeResponse me() {
        return tenantService.describeCaller();
    }
}
