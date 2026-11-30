package io.github.yolandakok.authservice.authz.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.yolandakok.authservice.authz.exception.TenantContextMissingException;
import io.github.yolandakok.authservice.authz.keycloak.KeycloakClient;
import io.github.yolandakok.authservice.authz.model.AppUser;
import io.github.yolandakok.authservice.authz.model.Tenant;
import io.github.yolandakok.authservice.authz.service.TenantContextResolver;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The first cross-tenant negative test (SM-2): a tenant-scoped repository query returns nothing for another tenant's
 * row and refuses to run when no tenant is resolved.
 */
@SpringBootTest
@Testcontainers
class AppUserRepositoryTenantScopeTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

    @DynamicPropertySource
    static void keycloakProperties(DynamicPropertyRegistry registry) {
        registry.add("keycloak.client-secret", () -> UUID.randomUUID().toString());
    }

    @MockitoBean
    private KeycloakClient keycloakClient;

    @Autowired
    private AppUserRepository appUserRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private TenantContextResolver resolver;

    private UUID acme;
    private UUID globex;
    private UUID acmeUser;
    private UUID globexUser;

    @BeforeEach
    void setUp() {
        appUserRepository.deleteAll();
        tenantRepository.deleteAll();
        acme = UUID.randomUUID();
        globex = UUID.randomUUID();
        tenantRepository.saveAllAndFlush(List.of(new Tenant(acme, "Acme", "org-a"), new Tenant(globex, "Globex", "org-g")));
        acmeUser = UUID.randomUUID();
        globexUser = UUID.randomUUID();
        appUserRepository.saveAllAndFlush(List.of(
                new AppUser(acmeUser, acme, "dana@acme.test", true),
                new AppUser(globexUser, globex, "gus@globex.test", true)));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void findsOnlyTheUsersOfTheCurrentTenant() {
        resolver.resolve(List.of(acme.toString()), acmeUser.toString());

        assertThat(appUserRepository.findCurrentTenantUser(acmeUser)).isPresent();
        assertThat(appUserRepository.findCurrentTenantUser(globexUser)).isEmpty();
    }

    @Test
    void theOtherTenantSeesTheOtherUser() {
        resolver.resolve(List.of(globex.toString()), globexUser.toString());

        assertThat(appUserRepository.findCurrentTenantUser(globexUser)).isPresent();
        assertThat(appUserRepository.findCurrentTenantUser(acmeUser)).isEmpty();
    }

    @Test
    void failsInsteadOfReadingEverythingWhenNoTenantIsResolved() {
        assertThatThrownBy(() -> appUserRepository.findCurrentTenantUser(acmeUser))
                .isInstanceOf(TenantContextMissingException.class);
    }
}
