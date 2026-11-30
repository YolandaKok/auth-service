package io.github.yolandakok.authservice.authz.web;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoint that only a Tenant Admin may call, to prove the method-security rule that the future Tenant
 * Admin endpoints will use. It exists in test sources only and is not part of the product.
 */
@RestController
class TenantAdminProbeController {

    @GetMapping("/api/test/tenant-admin-probe")
    @PreAuthorize("hasRole('tenant-admin')")
    String probe() {
        return "ok";
    }
}
