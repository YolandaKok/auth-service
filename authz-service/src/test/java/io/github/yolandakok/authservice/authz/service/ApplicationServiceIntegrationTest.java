package io.github.yolandakok.authservice.authz.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.yolandakok.authservice.authz.dto.RegisterApplicationRequest;
import io.github.yolandakok.authservice.authz.keycloak.KeycloakClient;
import io.github.yolandakok.authservice.authz.model.Application;
import io.github.yolandakok.authservice.authz.repository.ApplicationRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The uniqueness guarantees of registered applications against real PostgreSQL: the constraints are the final guard.
 */
@SpringBootTest
@Testcontainers
class ApplicationServiceIntegrationTest {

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
    private ApplicationService applicationService;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM application");
    }

    @Test
    void theDatabaseRefusesADuplicateKeyEvenWithoutTheServiceCheck() {
        applicationRepository.saveAndFlush(new Application(UUID.randomUUID(), "billing", "Billing", "billing-client"));

        assertThatThrownBy(() -> applicationRepository.saveAndFlush(
                new Application(UUID.randomUUID(), "billing", "Other", "other-client")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseRefusesADuplicateClientIdEvenWithoutTheServiceCheck() {
        applicationRepository.saveAndFlush(new Application(UUID.randomUUID(), "billing", "Billing", "billing-client"));

        assertThatThrownBy(() -> applicationRepository.saveAndFlush(
                new Application(UUID.randomUUID(), "other", "Other", "billing-client")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void twoRequestsForTheSameKeyAtOnceStoreOneApplication() throws Exception {
        int callers = 4;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(callers);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < callers; i++) {
                String clientId = "client-" + i;
                Callable<Boolean> register = () -> {
                    start.await();
                    try {
                        applicationService.register(new RegisterApplicationRequest("billing", "Billing", clientId));
                        return true;
                    } catch (RuntimeException refused) {
                        return false;
                    }
                };
                results.add(pool.submit(register));
            }
            start.countDown();
            int succeeded = 0;
            for (Future<Boolean> result : results) {
                try {
                    if (result.get()) {
                        succeeded++;
                    }
                } catch (ExecutionException unexpected) {
                    throw new AssertionError(unexpected);
                }
            }

            assertThat(succeeded).isEqualTo(1);
            assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM application", Integer.class)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }
}
