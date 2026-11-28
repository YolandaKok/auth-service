package io.github.yolandakok.authservice.authz.exception;

/**
 * The identity provider could not complete a tenant step. The message names the step and the tenant (id or name) it
 * was for, and never carries provider text.
 */
public class TenantProvisioningException extends RuntimeException {

    public TenantProvisioningException(String action, String tenant, Throwable cause) {
        super("Tenant " + action + " failed for tenant '" + tenant + "'", cause);
    }
}
