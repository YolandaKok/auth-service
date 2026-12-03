package io.github.yolandakok.authservice.authz.web;

import io.github.yolandakok.authservice.authz.config.OpenApiConfig;
import io.github.yolandakok.authservice.authz.dto.ApplicationResponse;
import io.github.yolandakok.authservice.authz.dto.RegisterApplicationRequest;
import io.github.yolandakok.authservice.authz.service.ApplicationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/platform/applications")
@Tag(name = "Platform applications", description = "Registration of applications for the Platform Admin")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
public class ApplicationController {

    private static final String PROBLEM_JSON = "application/problem+json";

    private final ApplicationService applicationService;

    public ApplicationController(ApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @PostMapping
    @Operation(summary = "Register an application",
            description = "Records an application that relies on the authorization service: a unique lowercase key, a "
                    + "name and the unique Keycloak client id. Only the record is created; the Keycloak client itself "
                    + "must exist in the realm. Requires the platform-admin role.")
    @ApiResponse(responseCode = "201", description = "Application registered")
    @ApiResponse(responseCode = "400", description = "Invalid request",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Missing or invalid token",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The caller is not a Platform Admin",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The key or the Keycloak client id is already registered",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<ApplicationResponse> register(@Valid @RequestBody RegisterApplicationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(applicationService.register(request));
    }
}
