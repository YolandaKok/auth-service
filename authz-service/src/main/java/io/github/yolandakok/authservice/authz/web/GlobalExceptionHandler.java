package io.github.yolandakok.authservice.authz.web;

import io.github.yolandakok.authservice.authz.exception.TenantAdminAlreadyExistsException;
import io.github.yolandakok.authservice.authz.exception.TenantNameAlreadyExistsException;
import io.github.yolandakok.authservice.authz.exception.TenantProvisioningException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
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
