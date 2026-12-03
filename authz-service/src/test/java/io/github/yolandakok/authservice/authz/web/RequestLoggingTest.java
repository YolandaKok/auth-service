package io.github.yolandakok.authservice.authz.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.yolandakok.authservice.authz.keycloak.KeycloakClient;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The request log line: one DEBUG line per request with method, path, status, tenant id and subject, and nothing
 * else from the request.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class RequestLoggingTest {

    private static final String LOGGER = "io.github.yolandakok.authservice.authz.config.RequestLoggingFilter";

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
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private ListAppender<ILoggingEvent> appender;
    private Logger logger;

    @BeforeEach
    void captureLog() {
        jdbcTemplate.update("DELETE FROM app_user");
        jdbcTemplate.update("DELETE FROM tenant");
        logger = (Logger) LoggerFactory.getLogger(LOGGER);
        logger.setLevel(Level.DEBUG);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void releaseLog() {
        logger.detachAppender(appender);
    }

    private List<String> lines() {
        return appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    @Test
    void logsTenantAndSubjectWithoutTheQueryString() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO tenant (id, name, keycloak_organization_id, created_at) VALUES (?, ?, ?, now())",
                tenant, "Acme", "org-" + tenant);
        jdbcTemplate.update("INSERT INTO app_user (id, tenant_id, email, tenant_admin, created_at) "
                + "VALUES (?, ?, ?, true, now())", user, tenant, "dana@acme.test");

        mockMvc.perform(get("/api/me").queryParam("secret", "s3cr3t-query")
                        .with(jwt().jwt(jwt -> jwt.subject(user.toString()).claim("organization", List.of(tenant.toString())))))
                .andExpect(status().isOk());

        assertThat(lines()).singleElement().satisfies(line -> assertThat(line)
                .startsWith("GET /api/me -> 200 in ")
                .contains("tenant=" + tenant)
                .contains("subject=" + user)
                .doesNotContain("s3cr3t-query")
                .doesNotContain("Bearer"));
    }

    @Test
    void logsAnonymousForAnUnauthenticatedRequestAndItsStatus() throws Exception {
        mockMvc.perform(get("/api/me")).andExpect(status().isUnauthorized());

        assertThat(lines()).singleElement().satisfies(line -> assertThat(line)
                .startsWith("GET /api/me -> 401 in ")
                .contains("tenant=anonymous")
                .contains("subject=anonymous"));
    }

    @Test
    void logsADeniedTenantRequestAsAnonymous() throws Exception {
        mockMvc.perform(get("/api/me").with(jwt().jwt(jwt -> jwt.subject(UUID.randomUUID().toString()))))
                .andExpect(status().isForbidden());

        assertThat(lines()).singleElement().satisfies(line -> assertThat(line)
                .contains("-> 403")
                .contains("tenant=anonymous")
                .contains("subject=anonymous"));
    }

    @Test
    void doesNotLogAtInfoLevel() throws Exception {
        logger.setLevel(Level.INFO);

        mockMvc.perform(get("/api/me")).andExpect(status().isUnauthorized());

        assertThat(lines()).isEmpty();
    }
}
