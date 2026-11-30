package io.github.yolandakok.authservice.authz.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.yolandakok.authservice.authz.keycloak.KeycloakClient;
import java.time.Instant;
import java.util.List;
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
 * {@code GET /api/me} and the tenant-scoped rules through the real security chain with real PostgreSQL. Tokens are
 * simulated with {@code jwt()}; real Keycloak tokens are covered end to end elsewhere.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class MeControllerTest {

    private static final String ME = "/api/me";
    private static final String PROBE = "/api/test/tenant-admin-probe";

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

    private UUID acme;
    private UUID globex;
    private UUID acmeAdmin;
    private UUID acmeMember;
    private UUID globexAdmin;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM app_user");
        jdbcTemplate.update("DELETE FROM tenant");
        acme = tenant("Acme");
        globex = tenant("Globex");
        acmeAdmin = user(acme, "dana@acme.test", true);
        acmeMember = user(acme, "sam@acme.test", false);
        globexAdmin = user(globex, "gus@globex.test", true);
    }

    private UUID tenant(String name) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO tenant (id, name, keycloak_organization_id, created_at) VALUES (?, ?, ?, now())",
                id, name, "org-" + id);
        return id;
    }

    private UUID user(UUID tenantId, String email, boolean admin) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO app_user (id, tenant_id, email, tenant_admin, created_at) "
                + "VALUES (?, ?, ?, ?, now())", id, tenantId, email, admin);
        return id;
    }

    private static RequestPostProcessor token(Object organizationClaim, UUID subject) {
        return jwt().jwt(jwt -> {
            jwt.subject(subject.toString());
            if (organizationClaim != null) {
                jwt.claim("organization", organizationClaim);
            }
        });
    }

    @Test
    void aTenantAdminSeesItsTenantAndSubject() throws Exception {
        mockMvc.perform(get(ME).with(token(List.of(acme.toString()), acmeAdmin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(acme.toString()))
                .andExpect(jsonPath("$.tenantName").value("Acme"))
                .andExpect(jsonPath("$.subject").value(acmeAdmin.toString()))
                .andExpect(jsonPath("$.tenantAdmin").value(true));
    }

    @Test
    void aMemberIsNotATenantAdmin() throws Exception {
        mockMvc.perform(get(ME).with(token(List.of(acme.toString()), acmeMember)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value(acmeMember.toString()))
                .andExpect(jsonPath("$.tenantAdmin").value(false));
    }

    @Test
    void deniesATokenWithoutAnOrganizationClaim() throws Exception {
        mockMvc.perform(get(ME).with(token(null, acmeAdmin)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(content().string(not(containsString(acme.toString()))));
        mockMvc.perform(get(ME).with(token(List.of(), acmeAdmin))).andExpect(status().isForbidden());
    }

    @Test
    void deniesSeveralAliasesAndAnAliasThatIsNotATenantId() throws Exception {
        mockMvc.perform(get(ME).with(token(List.of(acme.toString(), globex.toString()), acmeAdmin)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(ME).with(token(List.of("acme"), acmeAdmin))).andExpect(status().isForbidden());
    }

    @Test
    void deniesAnUnknownTenant() throws Exception {
        mockMvc.perform(get(ME).with(token(List.of(UUID.randomUUID().toString()), acmeAdmin)))
                .andExpect(status().isForbidden());
    }

    @Test
    void deniesADisabledTenantEvenWithAValidToken() throws Exception {
        jdbcTemplate.update("UPDATE tenant SET disabled_at = ? WHERE id = ?", java.sql.Timestamp.from(Instant.now()), acme);

        mockMvc.perform(get(ME).with(token(List.of(acme.toString()), acmeAdmin))).andExpect(status().isForbidden());
        mockMvc.perform(get(ME).with(token(List.of(globex.toString()), globexAdmin))).andExpect(status().isOk());
    }

    @Test
    void deniesASubjectWithoutAUserRowInThatTenant() throws Exception {
        mockMvc.perform(get(ME).with(token(List.of(acme.toString()), UUID.randomUUID())))
                .andExpect(status().isForbidden());
    }

    @Test
    void aTenantAdminOfAnotherTenantCannotActInThisOne() throws Exception {
        // Globex's admin presents Acme's organization: the user row is not in Acme.
        mockMvc.perform(get(ME).with(token(List.of(acme.toString()), globexAdmin)))
                .andExpect(status().isForbidden());
    }

    @Test
    void tenantAndUserSelectorsInTheRequestAreIgnored() throws Exception {
        mockMvc.perform(get(ME)
                        .param("tenantId", globex.toString())
                        .param("userId", globexAdmin.toString())
                        .header("X-Tenant-Id", globex.toString())
                        .with(token(List.of(acme.toString()), acmeMember)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(acme.toString()))
                .andExpect(jsonPath("$.subject").value(acmeMember.toString()));
    }

    @Test
    void aPlatformAdminTokenHasNoTenantAndIsDenied() throws Exception {
        mockMvc.perform(get(ME).with(jwt().jwt(jwt -> jwt.subject(UUID.randomUUID().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_platform-admin"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void aRequestWithoutATokenIsUnauthorized() throws Exception {
        mockMvc.perform(get(ME))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"));
    }

    @Test
    void aTenantAdminOnlyEndpointAdmitsAdminsAndRefusesMembers() throws Exception {
        mockMvc.perform(get(PROBE).with(token(List.of(acme.toString()), acmeAdmin))).andExpect(status().isOk());
        mockMvc.perform(get(PROBE).with(token(List.of(acme.toString()), acmeMember)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void anUnknownTenantScopedPathIsDeniedWithoutATenantAndNotFoundWithOne() throws Exception {
        mockMvc.perform(get("/api/unknown").with(token(null, acmeAdmin))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/unknown").with(token(List.of(acme.toString()), acmeAdmin)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void platformEndpointsDoNotRunTheTenantResolution() throws Exception {
        // A Platform Admin has no organization; the platform path must not be denied for that reason.
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/platform/tenants/" + UUID.randomUUID() + "/disable")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_platform-admin"))))
                .andExpect(status().isNotFound());
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM tenant", Integer.class)).isEqualTo(2);
    }
}
