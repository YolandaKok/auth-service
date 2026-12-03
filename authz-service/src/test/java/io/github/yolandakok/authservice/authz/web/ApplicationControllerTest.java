package io.github.yolandakok.authservice.authz.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.yolandakok.authservice.authz.keycloak.KeycloakClient;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The register-application endpoint through the real security chain and exception handler, with real PostgreSQL.
 * Tokens are simulated with {@code jwt()}; real tokens are covered by the smoke test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ApplicationControllerTest {

    private static final String ENDPOINT = "/api/platform/applications";
    private static final String BODY = "{\"key\":\"billing\",\"name\":\"Billing\",\"clientId\":\"billing-client\"}";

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

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM application");
    }

    private static RequestPostProcessor platformAdmin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_platform-admin"));
    }

    private int applicationCount() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM application", Integer.class);
    }

    @Test
    void registersAnApplicationForAPlatformAdmin() throws Exception {
        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.key").value("billing"))
                .andExpect(jsonPath("$.name").value("Billing"))
                .andExpect(jsonPath("$.clientId").value("billing-client"));

        assertThat(applicationCount()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT keycloak_client_id FROM application WHERE app_key = 'billing'",
                String.class)).isEqualTo("billing-client");
    }

    @Test
    void refusesADuplicateKey() throws Exception {
        register(BODY);

        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"billing\",\"name\":\"Other\",\"clientId\":\"other-client\"}"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("An application with this key already exists."))
                .andExpect(content().string(not(containsString("other-client"))));

        assertThat(applicationCount()).isEqualTo(1);
    }

    @Test
    void refusesADuplicateClientId() throws Exception {
        register(BODY);

        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"other\",\"name\":\"Other\",\"clientId\":\"billing-client\"}"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("An application with this Keycloak client id already exists."));

        assertThat(applicationCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"key\":\"Billing\",\"name\":\"Billing\",\"clientId\":\"c\"}",
            "{\"key\":\"bill ing\",\"name\":\"Billing\",\"clientId\":\"c\"}",
            "{\"key\":\"-billing\",\"name\":\"Billing\",\"clientId\":\"c\"}",
            "{\"key\":\"\",\"name\":\"Billing\",\"clientId\":\"c\"}",
            "{\"key\":\"billing\",\"name\":\"\",\"clientId\":\"c\"}",
            "{\"key\":\"billing\",\"name\":\"Billing\",\"clientId\":\"has space\"}",
            "{\"key\":\"billing\",\"name\":\"Billing\"}",
            "{}"})
    void rejectsAnInvalidBodyAndStoresNothing(String body) throws Exception {
        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));

        assertThat(applicationCount()).isZero();
    }

    @Test
    void doesNotLowercaseAnUppercaseKey() throws Exception {
        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"BILLING\",\"name\":\"Billing\",\"clientId\":\"billing-client\"}"))
                .andExpect(status().isBadRequest());

        assertThat(applicationCount()).isZero();
    }

    @Test
    void rejectsARequestWithoutAToken() throws Exception {
        mockMvc.perform(post(ENDPOINT).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));

        assertThat(applicationCount()).isZero();
    }

    @Test
    void rejectsACallerWithoutThePlatformAdminRole() throws Exception {
        mockMvc.perform(post(ENDPOINT).with(jwt()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));

        assertThat(applicationCount()).isZero();
    }

    @Test
    void rejectsATenantAdmin() throws Exception {
        mockMvc.perform(post(ENDPOINT).with(jwt().authorities(new SimpleGrantedAuthority("ROLE_tenant-admin")))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());

        assertThat(applicationCount()).isZero();
    }

    private void register(String body) throws Exception {
        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }
}
