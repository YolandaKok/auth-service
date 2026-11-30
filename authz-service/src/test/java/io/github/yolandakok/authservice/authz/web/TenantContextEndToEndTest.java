package io.github.yolandakok.authservice.authz.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.yolandakok.authservice.authz.support.KeycloakTestSupport;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/**
 * The tenant context with real Keycloak tokens: the token of a tenant user carries the organization claim, and the
 * service resolves the tenant from it alone. Nothing is mocked.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@SuppressWarnings("unchecked")
class TenantContextEndToEndTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

    @DynamicPropertySource
    static void keycloakProperties(DynamicPropertyRegistry registry) {
        registry.add("keycloak.base-url", KeycloakTestSupport::baseUrl);
        registry.add("keycloak.client-secret", () -> KeycloakTestSupport.CLIENT_SECRET);
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", KeycloakTestSupport::issuerUri);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> KeycloakTestSupport.issuerUri() + "/protocol/openid-connect/certs");
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JsonMapper jsonMapper;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM app_user");
        jdbcTemplate.update("DELETE FROM tenant");
    }

    @Test
    void theTenantComesFromTheTokenAndSurvivesNothingTheCallerSends() throws Exception {
        String password = "Pw-" + UUID.randomUUID();
        Created acme = createTenant("Acme " + UUID.randomUUID(), password);
        Created globex = createTenant("Globex " + UUID.randomUUID(), password);

        String acmeToken = KeycloakTestSupport.userToken(acme.email, password);
        assertThat(organizationClaim(acmeToken)).containsExactly(acme.id);

        mockMvc.perform(get("/api/me")
                        .param("tenantId", globex.id)
                        .header("Authorization", "Bearer " + acmeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(acme.id))
                .andExpect(jsonPath("$.tenantName").value(acme.name))
                .andExpect(jsonPath("$.tenantAdmin").value(true));
        mockMvc.perform(get("/api/me")
                        .header("Authorization", "Bearer " + KeycloakTestSupport.userToken(globex.email, password)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(globex.id));
    }

    @Test
    void aTokenWithoutTheOrganizationScopeAndAPlatformAdminTokenAreDenied() throws Exception {
        String password = "Pw-" + UUID.randomUUID();
        Created acme = createTenant("Acme " + UUID.randomUUID(), password);
        String noScopeToken = KeycloakTestSupport.userTokenWithoutOrganizationScope(acme.email, password);

        mockMvc.perform(get("/api/me").header("Authorization", "Bearer " + noScopeToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/me")
                        .header("Authorization", "Bearer " + KeycloakTestSupport.platformAdminToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void aTokenIssuedBeforeTheTenantWasDisabledIsDeniedAfterwards() throws Exception {
        String password = "Pw-" + UUID.randomUUID();
        Created acme = createTenant("Acme " + UUID.randomUUID(), password);
        String acmeToken = KeycloakTestSupport.userToken(acme.email, password);
        mockMvc.perform(get("/api/me").header("Authorization", "Bearer " + acmeToken)).andExpect(status().isOk());

        mockMvc.perform(post("/api/platform/tenants/" + acme.id + "/disable")
                        .header("Authorization", "Bearer " + KeycloakTestSupport.platformAdminToken()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/me").header("Authorization", "Bearer " + acmeToken))
                .andExpect(status().isForbidden());
    }

    private record Created(String id, String name, String email) {
    }

    private Created createTenant(String name, String password) throws Exception {
        String email = "admin-" + UUID.randomUUID() + "@example.test";
        MvcResult result = mockMvc.perform(post("/api/platform/tenants")
                        .header("Authorization", "Bearer " + KeycloakTestSupport.platformAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(Map.of("name", name, "adminEmail", email))))
                .andExpect(status().isCreated())
                .andReturn();
        Map<String, Object> body = jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
        String userId = jdbcTemplate.queryForObject("SELECT id::text FROM app_user WHERE email = ?", String.class, email);
        KeycloakTestSupport.makeLoginReady(userId, password);
        return new Created((String) body.get("id"), name, email);
    }

    private List<String> organizationClaim(String token) throws Exception {
        byte[] payload = Base64.getUrlDecoder().decode(token.split("\\.")[1]);
        Map<String, Object> claims = jsonMapper.readValue(payload, Map.class);
        return (List<String>) claims.get("organization");
    }
}
