package io.github.yolandakok.authservice.authz.service;

/**
 * The identity provider could not complete a provisioning step. The message never carries provider text.
 */
public class TenantProvisioningException extends RuntimeException {

    public TenantProvisioningException(Throwable cause) {
        super("Tenant provisioning failed", cause);
    }
}
