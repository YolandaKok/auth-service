package io.github.yolandakok.authservice.authz.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * The one place that turns exceptions into RFC 9457 problem details. The {@code detail} is always a fixed sentence:
 * never exception text, and never anything about another tenant.
 */
@RestControllerAdvice
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(TenantNameAlreadyExistsException.class)
    ProblemDetail handleTenantNameTaken() {
        return ProblemDetails.of(HttpStatus.CONFLICT, "A tenant with this name already exists.");
    }

    @ExceptionHandler(TenantAdminAlreadyExistsException.class)
    ProblemDetail handleTenantAdminExists() {
        return ProblemDetails.of(HttpStatus.CONFLICT, "A user with the initial admin email already exists.");
    }

    @ExceptionHandler(ApplicationKeyAlreadyExistsException.class)
    ProblemDetail handleApplicationKeyTaken() {
        return ProblemDetails.of(HttpStatus.CONFLICT, "An application with this key already exists.");
    }

    @ExceptionHandler(ApplicationClientIdAlreadyExistsException.class)
    ProblemDetail handleApplicationClientIdTaken() {
        return ProblemDetails.of(HttpStatus.CONFLICT, "An application with this Keycloak client id already exists.");
    }

    @ExceptionHandler(ApplicationNotFoundException.class)
    ProblemDetail handleApplicationNotFound() {
        return ProblemDetails.of(HttpStatus.NOT_FOUND, "The application was not found.");
    }

    @ExceptionHandler(TenantNotFoundException.class)
    ProblemDetail handleTenantNotFound() {
        return ProblemDetails.of(HttpStatus.NOT_FOUND, "The tenant was not found.");
    }

    @ExceptionHandler({TenantContextMissingException.class, AccessDeniedException.class})
    ProblemDetail handleAccessDenied() {
        return ProblemDetails.of(HttpStatus.FORBIDDEN, "You are not allowed to access this resource.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail handleDataIntegrityViolation() {
        return ProblemDetails.of(HttpStatus.CONFLICT, "The request conflicts with existing data.");
    }

    @ExceptionHandler(TenantProvisioningException.class)
    ProblemDetail handleProvisioningFailure(TenantProvisioningException exception) {
        LOG.warn("Tenant provisioning failed", exception);
        return ProblemDetails.of(HttpStatus.BAD_GATEWAY, "The identity provider could not complete the request.");
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception exception) {
        LOG.error("Unhandled exception", exception);
        return ProblemDetails.of(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred.");
    }
}
