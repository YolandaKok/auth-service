package io.github.yolandakok.authservice.authz.exception;

/**
 * The caller's token does not resolve to an active tenant and a known user. The message names the value that failed
 * (alias, tenant id or subject), never the token.
 */
public class TenantAccessDeniedException extends RuntimeException {

    public TenantAccessDeniedException(String reason) {
        super("Tenant resolution denied: " + reason);
    }
}
