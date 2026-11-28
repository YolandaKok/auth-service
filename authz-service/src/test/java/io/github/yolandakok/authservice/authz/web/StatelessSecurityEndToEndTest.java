package io.github.yolandakok.authservice.authz.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.yolandakok.authservice.authz.support.KeycloakTestSupport;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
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

/**
 * Proves the premise that makes disabling CSRF protection safe: the API authenticates only through a bearer token in
 * the {@code Authorization} header, and nothing a browser attaches on its own (cookies, a session, basic auth, a token
 * in the URL or in a form body) authenticates a request or is ever set by the service. Real Keycloak tokens, real
 * security chain.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class StatelessSecurityEndToEndTest {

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

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM app_user");
        jdbcTemplate.update("DELETE FROM tenant");
    }

    @Test
    void aCrossSiteRequestCarryingOnlyCookiesIsUnauthorized() throws Exception {
        mockMvc.perform(post(ENDPOINT)
                        .header("Origin", "https://evil.example")
                        .header("Cookie", "JSESSIONID=forged; SESSION=forged")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isUnauthorized());

        assertNothingCreated();
    }

    @Test
    void aTokenInTheUrlIsNotAccepted() throws Exception {
        mockMvc.perform(post(ENDPOINT + "?access_token=" + KeycloakTestSupport.platformAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isUnauthorized());

        assertNothingCreated();
    }

    @Test
    void aTokenInAFormBodyIsNotAccepted() throws Exception {
        mockMvc.perform(post(ENDPOINT)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("access_token", KeycloakTestSupport.platformAdminToken())
                        .param("name", "Nope")
                        .param("adminEmail", email()))
                .andExpect(status().isUnauthorized());

        assertNothingCreated();
    }

    @Test
    void basicAuthenticationIsNotAccepted() throws Exception {
        String credentials = Base64.getEncoder().encodeToString(
                ("platform-admin:" + KeycloakTestSupport.PLATFORM_ADMIN_PASSWORD).getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", "Basic " + credentials)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isUnauthorized());

        assertNothingCreated();
    }

    @Test
    void theServiceNeverSetsACookieOrStartsASession() throws Exception {
        MvcResult created = mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", "Bearer " + KeycloakTestSupport.platformAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isCreated())
                .andReturn();
        MvcResult unauthorized = mockMvc.perform(post(ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isUnauthorized())
                .andReturn();
        MvcResult health = mockMvc.perform(get("/actuator/health")).andExpect(status().isOk()).andReturn();

        for (MvcResult result : new MvcResult[] {created, unauthorized, health}) {
            assertThat(result.getResponse().getHeaders("Set-Cookie")).isEmpty();
            assertThat(result.getRequest().getSession(false)).isNull();
        }
    }

    private void assertNothingCreated() {
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM tenant", Integer.class)).isZero();
    }

    private static String body() {
        return "{\"name\":\"Csrf " + UUID.randomUUID() + "\",\"adminEmail\":\"" + email() + "\"}";
    }

    private static String email() {
        return "csrf-" + UUID.randomUUID() + "@example.test";
    }
}
