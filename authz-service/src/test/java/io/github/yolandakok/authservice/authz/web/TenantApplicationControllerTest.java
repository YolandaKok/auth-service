package io.github.yolandakok.authservice.authz.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.yolandakok.authservice.authz.keycloak.KeycloakClient;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
 * Enabling and disabling an application for a tenant through the real security chain and exception handler, with real
 * PostgreSQL. Tokens are simulated with {@code jwt()}; real tokens are covered by the smoke test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class TenantApplicationControllerTest {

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

    private UUID tenantId;
    private UUID applicationId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM tenant_application");
        jdbcTemplate.update("DELETE FROM app_user");
        jdbcTemplate.update("DELETE FROM tenant");
        jdbcTemplate.update("DELETE FROM application");
        tenantId = UUID.randomUUID();
        applicationId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO tenant (id, name, keycloak_organization_id, created_at) VALUES (?, ?, ?, now())",
                tenantId, "Acme", "org-" + tenantId);
        jdbcTemplate.update("INSERT INTO application (id, app_key, name, keycloak_client_id, created_at) "
                + "VALUES (?, 'billing', 'Billing', 'billing-client', now())", applicationId);
    }

    private static RequestPostProcessor platformAdmin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_platform-admin"));
    }

    private String path() {
        return "/api/platform/tenants/" + tenantId + "/applications/billing";
    }

    private int enablements() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM tenant_application", Integer.class);
    }

    @Test
    void enablesAnApplicationAndEnablingAgainChangesNothing() throws Exception {
        mockMvc.perform(put(path()).with(platformAdmin())).andExpect(status().isNoContent());
        mockMvc.perform(put(path()).with(platformAdmin())).andExpect(status().isNoContent());

        assertThat(enablements()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM tenant_application WHERE tenant_id = ? AND application_id = ?", Integer.class,
                tenantId, applicationId)).isEqualTo(1);
    }

    @Test
    void disablesOnlyTheEnablementAndRepeatingIsSafe() throws Exception {
        mockMvc.perform(put(path()).with(platformAdmin())).andExpect(status().isNoContent());

        mockMvc.perform(delete(path()).with(platformAdmin())).andExpect(status().isNoContent());
        mockMvc.perform(delete(path()).with(platformAdmin())).andExpect(status().isNoContent());

        assertThat(enablements()).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM application", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM tenant", Integer.class)).isEqualTo(1);
    }

    @Test
    void disablingAnApplicationThatWasNeverEnabledIsSafe() throws Exception {
        mockMvc.perform(delete(path()).with(platformAdmin())).andExpect(status().isNoContent());

        assertThat(enablements()).isZero();
    }

    @Test
    void enablesAgainAfterDisabling() throws Exception {
        mockMvc.perform(put(path()).with(platformAdmin())).andExpect(status().isNoContent());
        mockMvc.perform(delete(path()).with(platformAdmin())).andExpect(status().isNoContent());
        mockMvc.perform(put(path()).with(platformAdmin())).andExpect(status().isNoContent());

        assertThat(enablements()).isEqualTo(1);
    }

    @Test
    void enablingForADisabledTenantIsAllowed() throws Exception {
        jdbcTemplate.update("UPDATE tenant SET disabled_at = now() WHERE id = ?", tenantId);

        mockMvc.perform(put(path()).with(platformAdmin())).andExpect(status().isNoContent());

        assertThat(enablements()).isEqualTo(1);
    }

    @Test
    void answers404ForAnUnknownTenant() throws Exception {
        String unknown = "/api/platform/tenants/" + UUID.randomUUID() + "/applications/billing";

        mockMvc.perform(put(unknown).with(platformAdmin()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("The tenant was not found."));
        mockMvc.perform(delete(unknown).with(platformAdmin())).andExpect(status().isNotFound());

        assertThat(enablements()).isZero();
    }

    @Test
    void answers404ForAnUnknownApplication() throws Exception {
        String unknown = "/api/platform/tenants/" + tenantId + "/applications/nope";

        mockMvc.perform(put(unknown).with(platformAdmin()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("The application was not found."))
                .andExpect(content().string(not(containsString("nope"))));
        mockMvc.perform(delete(unknown).with(platformAdmin())).andExpect(status().isNotFound());

        assertThat(enablements()).isZero();
    }

    @Test
    void answers400ForAMalformedTenantId() throws Exception {
        mockMvc.perform(put("/api/platform/tenants/not-a-uuid/applications/billing").with(platformAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));

        assertThat(enablements()).isZero();
    }

    @Test
    void rejectsARequestWithoutAToken() throws Exception {
        mockMvc.perform(put(path()))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(delete(path())).andExpect(status().isUnauthorized());

        assertThat(enablements()).isZero();
    }

    @Test
    void rejectsACallerWithoutThePlatformAdminRole() throws Exception {
        mockMvc.perform(put(path()).with(jwt()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));
        mockMvc.perform(put(path()).with(jwt().authorities(new SimpleGrantedAuthority("ROLE_tenant-admin"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete(path()).with(jwt())).andExpect(status().isForbidden());

        assertThat(enablements()).isZero();
    }
}
