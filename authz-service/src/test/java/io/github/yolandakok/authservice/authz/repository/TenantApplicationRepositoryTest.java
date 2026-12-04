package io.github.yolandakok.authservice.authz.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.yolandakok.authservice.authz.exception.TenantContextMissingException;
import io.github.yolandakok.authservice.authz.keycloak.KeycloakClient;
import io.github.yolandakok.authservice.authz.model.AppUser;
import io.github.yolandakok.authservice.authz.model.Application;
import io.github.yolandakok.authservice.authz.model.Tenant;
import io.github.yolandakok.authservice.authz.service.TenantApplicationService;
import io.github.yolandakok.authservice.authz.service.TenantContextResolver;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Enablement storage against real PostgreSQL: idempotent enable and disable, concurrency, and the cross-tenant negative
 * test of the tenant-scoped check (SM-2).
 */
@SpringBootTest
@Testcontainers
class TenantApplicationRepositoryTest {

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
    private TenantApplicationRepository repository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private AppUserRepository appUserRepository;
    @Autowired
    private ApplicationRepository applicationRepository;
    @Autowired
    private TenantContextResolver resolver;
    @Autowired
    private TenantApplicationService service;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID acme;
    private UUID globex;
    private UUID acmeUser;
    private UUID globexUser;
    private UUID billing;
    private UUID reporting;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM tenant_application");
        appUserRepository.deleteAll();
        tenantRepository.deleteAll();
        applicationRepository.deleteAll();
        acme = UUID.randomUUID();
        globex = UUID.randomUUID();
        tenantRepository.saveAllAndFlush(List.of(new Tenant(acme, "Acme", "org-a"), new Tenant(globex, "Globex", "org-g")));
        acmeUser = UUID.randomUUID();
        globexUser = UUID.randomUUID();
        appUserRepository.saveAllAndFlush(List.of(
                new AppUser(acmeUser, acme, "dana@acme.test", true),
                new AppUser(globexUser, globex, "gus@globex.test", true)));
        billing = UUID.randomUUID();
        reporting = UUID.randomUUID();
        applicationRepository.saveAllAndFlush(List.of(
                new Application(billing, "billing", "Billing", "billing-client"),
                new Application(reporting, "reporting", "Reporting", "reporting-client")));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    private int enable(UUID tenant, UUID application) {
        return transaction.execute(status -> repository.enable(tenant, application));
    }

    private int disable(UUID tenant, UUID application) {
        return transaction.execute(status -> repository.disable(tenant, application));
    }

    @Test
    void enablingTwiceCreatesOneRowAndReportsWhetherItWasNew() {
        assertThat(enable(acme, billing)).isEqualTo(1);
        assertThat(enable(acme, billing)).isZero();

        assertThat(repository.count()).isEqualTo(1);
    }

    @Test
    void disablingRemovesOnlyThatEnablement() {
        enable(acme, billing);
        enable(acme, reporting);
        enable(globex, billing);

        assertThat(disable(acme, billing)).isEqualTo(1);
        assertThat(disable(acme, billing)).isZero();

        assertThat(repository.count()).isEqualTo(2);
        assertThat(applicationRepository.count()).isEqualTo(2);
        assertThat(tenantRepository.count()).isEqualTo(2);
    }

    @Test
    void anApplicationEnabledForOneTenantIsNotEnabledForAnother() {
        enable(acme, billing);

        resolver.resolve(List.of(acme.toString()), acmeUser.toString());
        assertThat(repository.existsForCurrentTenant(billing)).isTrue();
        assertThat(repository.existsForCurrentTenant(reporting)).isFalse();

        resolver.resolve(List.of(globex.toString()), globexUser.toString());
        assertThat(repository.existsForCurrentTenant(billing)).isFalse();
    }

    @Test
    void disablingForOneTenantLeavesTheOtherTenantsEnablement() {
        enable(acme, billing);
        enable(globex, billing);
        disable(acme, billing);

        resolver.resolve(List.of(acme.toString()), acmeUser.toString());
        assertThat(repository.existsForCurrentTenant(billing)).isFalse();
        resolver.resolve(List.of(globex.toString()), globexUser.toString());
        assertThat(repository.existsForCurrentTenant(billing)).isTrue();
    }

    @Test
    void theCheckFailsInsteadOfAnsweringWhenNoTenantIsResolved() {
        enable(acme, billing);

        assertThatThrownBy(() -> repository.existsForCurrentTenant(billing))
                .isInstanceOf(TenantContextMissingException.class);
    }

    @Test
    void concurrentEnablesAllSucceedAndStoreOneRow() throws Exception {
        int callers = 4;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(callers);
        try {
            List<Future<?>> results = new ArrayList<>();
            for (int i = 0; i < callers; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    service.enable(acme, "billing");
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> result : results) {
                result.get();
            }

            assertThat(repository.count()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }
}
