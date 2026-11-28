package io.github.yolandakok.authservice.authz.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.yolandakok.authservice.authz.support.KeycloakTestSupport;
import java.util.Date;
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
import org.springframework.web.client.RestClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/**
 * Creates tenants with real Keycloak tokens, a real Keycloak Admin API and real PostgreSQL: nothing is mocked.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@SuppressWarnings("unchecked")
class CreateTenantEndToEndTest {

    private static final String ENDPOINT = "/api/platform/tenants";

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
    void aPlatformAdminCreatesTwoIndependentTenants() throws Exception {
        String token = KeycloakTestSupport.platformAdminToken();
        String acmeEmail = uniqueEmail();
        String globexEmail = uniqueEmail();

        Map<String, Object> acme = createTenant(token, "Acme " + UUID.randomUUID(), acmeEmail);
        Map<String, Object> globex = createTenant(token, "Globex " + UUID.randomUUID(), globexEmail);

        assertThat(acme.get("id")).isNotEqualTo(globex.get("id"));
        assertThat((String) acme.get("temporaryPassword")).isNotBlank();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM tenant", Integer.class)).isEqualTo(2);
        assertOrganizationWithOneAdmin(acme, acmeEmail);
        assertOrganizationWithOneAdmin(globex, globexEmail);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM app_user WHERE tenant_admin", Integer.class))
                .isEqualTo(2);
    }

    @Test
    void aTokenWithoutThePlatformAdminRoleIsForbidden() throws Exception {
        mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", "Bearer " + KeycloakTestSupport.serviceAccountToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nope\",\"adminEmail\":\"" + uniqueEmail() + "\"}"))
                .andExpect(status().isForbidden());

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM tenant", Integer.class)).isZero();
    }

    @Test
    void aMalformedTokenIsUnauthorized() throws Exception {
        mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", "Bearer not-a-jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nope\",\"adminEmail\":\"" + uniqueEmail() + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aTokenSignedByAnotherKeyIsUnauthorized() throws Exception {
        RSAKey foreignKey = new RSAKeyGenerator(2048).keyID(UUID.randomUUID().toString()).generate();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(KeycloakTestSupport.issuerUri())
                .subject(UUID.randomUUID().toString())
                .expirationTime(new Date(System.currentTimeMillis() + 60_000))
                .claim("realm_access", Map.of("roles", List.of("platform-admin")))
                .build();
        SignedJWT forged = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(foreignKey.getKeyID()).build(), claims);
        forged.sign(new RSASSASigner(foreignKey));

        mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", "Bearer " + forged.serialize())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nope\",\"adminEmail\":\"" + uniqueEmail() + "\"}"))
                .andExpect(status().isUnauthorized());

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM tenant", Integer.class)).isZero();
    }

    @Test
    void disablingATenantStopsItsUsersFromLoggingInAndLeavesAnotherTenantAlone() throws Exception {
        String token = KeycloakTestSupport.platformAdminToken();
        String acmeEmail = uniqueEmail();
        String globexEmail = uniqueEmail();
        String password = "Pw-" + UUID.randomUUID();
        Map<String, Object> acme = createTenant(token, "Acme " + UUID.randomUUID(), acmeEmail);
        Map<String, Object> globex = createTenant(token, "Globex " + UUID.randomUUID(), globexEmail);
        KeycloakTestSupport.makeLoginReady(userId(acmeEmail), password);
        KeycloakTestSupport.makeLoginReady(userId(globexEmail), password);
        String acmeSecondEmail = uniqueEmail();
        addMember(acme, acmeSecondEmail, password);
        assertThat(KeycloakTestSupport.passwordLoginStatus(acmeEmail, password)).isEqualTo(200);
        assertThat(KeycloakTestSupport.passwordLoginStatus(acmeSecondEmail, password)).isEqualTo(200);

        mockMvc.perform(post(ENDPOINT + "/" + acme.get("id") + "/disable")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(KeycloakTestSupport.passwordLoginError(acmeEmail, password)).isEqualTo("invalid_grant");
        assertThat(KeycloakTestSupport.passwordLoginError(acmeSecondEmail, password)).isEqualTo("invalid_grant");
        assertThat(KeycloakTestSupport.passwordLoginStatus(globexEmail, password)).isEqualTo(200);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT disabled_at IS NOT NULL FROM tenant WHERE id = ?", Boolean.class,
                UUID.fromString((String) acme.get("id")))).isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT disabled_at IS NULL FROM tenant WHERE id = ?", Boolean.class,
                UUID.fromString((String) globex.get("id")))).isTrue();
        assertThat(organizationEnabled(acme)).isFalse();
        assertThat(organizationEnabled(globex)).isTrue();
    }

    @Test
    void aTokenWithoutThePlatformAdminRoleCannotDisableATenant() throws Exception {
        Map<String, Object> acme = createTenant(
                KeycloakTestSupport.platformAdminToken(), "Acme " + UUID.randomUUID(), uniqueEmail());

        mockMvc.perform(post(ENDPOINT + "/" + acme.get("id") + "/disable")
                        .header("Authorization", "Bearer " + KeycloakTestSupport.serviceAccountToken()))
                .andExpect(status().isForbidden());

        assertThat(organizationEnabled(acme)).isTrue();
    }

    /** Adds a member straight in Keycloak, outside this service, to prove the disable covers every member. */
    private void addMember(Map<String, Object> tenant, String email, String password) {
        String organizationId = jdbcTemplate.queryForObject(
                "SELECT keycloak_organization_id FROM tenant WHERE id = ?", String.class,
                UUID.fromString((String) tenant.get("id")));
        String token = KeycloakTestSupport.serviceAccountToken();
        RestClient keycloak = RestClient.create(KeycloakTestSupport.baseUrl());
        String userPath = "/admin/realms/" + KeycloakTestSupport.REALM + "/users";
        String location = keycloak.post().uri(userPath).headers(headers -> headers.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", email, "email", email, "enabled", true))
                .retrieve().toBodilessEntity().getHeaders().getLocation().getPath();
        String userId = location.substring(location.lastIndexOf('/') + 1);
        keycloak.post().uri("/admin/realms/" + KeycloakTestSupport.REALM + "/organizations/" + organizationId + "/members")
                .headers(headers -> headers.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON).body(userId).retrieve().toBodilessEntity();
        KeycloakTestSupport.makeLoginReady(userId, password);
    }

    private String userId(String email) {
        return jdbcTemplate.queryForObject("SELECT id::text FROM app_user WHERE email = ?", String.class, email);
    }

    private boolean organizationEnabled(Map<String, Object> tenant) {
        String organizationId = jdbcTemplate.queryForObject(
                "SELECT keycloak_organization_id FROM tenant WHERE id = ?", String.class,
                UUID.fromString((String) tenant.get("id")));
        String adminToken = KeycloakTestSupport.serviceAccountToken();
        Map<String, Object> organization = RestClient.create(KeycloakTestSupport.baseUrl()).get()
                .uri("/admin/realms/" + KeycloakTestSupport.REALM + "/organizations/" + organizationId)
                .headers(headers -> headers.setBearerAuth(adminToken)).retrieve().body(Map.class);
        return Boolean.TRUE.equals(organization.get("enabled"));
    }

    private Map<String, Object> createTenant(String token, String name, String adminEmail) throws Exception {
        MvcResult result = mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(Map.of("name", name, "adminEmail", adminEmail))))
                .andExpect(status().isCreated())
                .andReturn();
        return jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    }

    private void assertOrganizationWithOneAdmin(Map<String, Object> tenant, String adminEmail) {
        String organizationId = jdbcTemplate.queryForObject(
                "SELECT keycloak_organization_id FROM tenant WHERE id = ?", String.class,
                UUID.fromString((String) tenant.get("id")));
        String adminToken = KeycloakTestSupport.serviceAccountToken();
        RestClient keycloak = RestClient.create(KeycloakTestSupport.baseUrl());
        String path = "/admin/realms/" + KeycloakTestSupport.REALM + "/organizations/" + organizationId;

        Map<String, Object> organization = keycloak.get().uri(path)
                .headers(headers -> headers.setBearerAuth(adminToken)).retrieve().body(Map.class);
        List<Map<String, Object>> members = keycloak.get().uri(path + "/members")
                .headers(headers -> headers.setBearerAuth(adminToken)).retrieve().body(List.class);

        assertThat(organization.get("alias")).isEqualTo(tenant.get("id"));
        assertThat(members).hasSize(1);
        assertThat(members.get(0).get("email")).isEqualTo(adminEmail);
    }

    private static String uniqueEmail() {
        return "admin-" + UUID.randomUUID() + "@example.test";
    }
}
