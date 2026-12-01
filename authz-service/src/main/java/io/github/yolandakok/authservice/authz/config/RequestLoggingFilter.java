package io.github.yolandakok.authservice.authz.config;

import io.github.yolandakok.authservice.authz.service.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Logs every request and its response at DEBUG: method, path without the query string, status, duration, tenant id and
 * subject (both {@code anonymous} when no tenant was resolved). It wraps the whole Spring Security chain so that 401
 * and 403 answers are logged too, and reads the tenant after the chain has run. Headers, cookies, tokens, query strings
 * and bodies are never logged.
 */
@Component
@Order(RequestLoggingFilter.ORDER)
class RequestLoggingFilter extends OncePerRequestFilter {

    /** One step before the Spring Security filter chain (-100), after the request context is bound (-105). */
    static final int ORDER = -101;

    static final String ANONYMOUS = "anonymous";

    private static final Logger LOG = LoggerFactory.getLogger(RequestLoggingFilter.class);

    private final TenantContext tenantContext;

    RequestLoggingFilter(TenantContext tenantContext) {
        this.tenantContext = tenantContext;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!LOG.isDebugEnabled()) {
            chain.doFilter(request, response);
            return;
        }
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long millis = (System.nanoTime() - start) / 1_000_000;
            String tenant = tenantContext.findTenantId().map(Object::toString).orElse(ANONYMOUS);
            String subject = tenantContext.findTenantId().isPresent() ? tenantContext.getSubject() : ANONYMOUS;
            LOG.debug("{} {} -> {} in {} ms, tenant={}, subject={}", request.getMethod(), safe(request.getRequestURI()),
                    response.getStatus(), millis, tenant, subject);
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value.replaceAll("\\p{Cntrl}", "_");
    }
}
