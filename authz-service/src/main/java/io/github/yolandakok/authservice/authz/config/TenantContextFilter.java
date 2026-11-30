package io.github.yolandakok.authservice.authz.config;

import io.github.yolandakok.authservice.authz.exception.TenantAccessDeniedException;
import io.github.yolandakok.authservice.authz.service.TenantContextResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Resolves the tenant of every tenant-scoped request from the verified token (AD-1). Every {@code /api/**} path except
 * {@code /api/platform/**} is tenant-scoped; a token that does not resolve to an active tenant and a known user is
 * denied with a 403 problem detail. Nothing in the request other than the token takes part.
 */
class TenantContextFilter extends OncePerRequestFilter {

    static final String TENANT_ADMIN_AUTHORITY = "ROLE_tenant-admin";

    private static final Logger LOG = LoggerFactory.getLogger(TenantContextFilter.class);

    private final TenantContextResolver resolver;
    private final AccessDeniedHandler accessDeniedHandler;

    TenantContextFilter(TenantContextResolver resolver, AccessDeniedHandler accessDeniedHandler) {
        this.resolver = resolver;
        this.accessDeniedHandler = accessDeniedHandler;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith("/api/") || path.startsWith("/api/platform/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken token)) {
            // Not authenticated: the authorization rules answer with 401.
            chain.doFilter(request, response);
            return;
        }
        Jwt jwt = token.getToken();
        boolean tenantAdmin;
        try {
            tenantAdmin = resolver.resolve(jwt.getClaim("organization"), jwt.getSubject());
        } catch (TenantAccessDeniedException denied) {
            LOG.warn("{}", denied.getMessage());
            accessDeniedHandler.handle(request, response, new AccessDeniedException(denied.getMessage(), denied));
            return;
        }
        if (tenantAdmin) {
            List<GrantedAuthority> authorities = new ArrayList<>(token.getAuthorities());
            authorities.add(new SimpleGrantedAuthority(TENANT_ADMIN_AUTHORITY));
            SecurityContextHolder.getContext().setAuthentication(
                    new JwtAuthenticationToken(jwt, authorities, token.getName()));
        }
        chain.doFilter(request, response);
    }
}
