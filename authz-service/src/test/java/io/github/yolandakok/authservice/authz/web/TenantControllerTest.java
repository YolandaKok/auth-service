package io.github.yolandakok.authservice.authz.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.yolandakok.authservice.authz.exception.KeycloakUnavailableException;
import io.github.yolandakok.authservice.authz.exception.KeycloakUserAlreadyExistsException;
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
 * The create-tenant endpoint through the real security chain and exception handler, with real PostgreSQL and a
 * mocked {@link KeycloakClient}. Tokens are simulated with {@code jwt()}; real tokens are covered end to end elsewhere.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class TenantControllerTest {

    private static final String ENDPOINT = "/api/platform/tenants";
    private static final String BODY = "{\"name\":\"Acme\",\"adminEmail\":\"dana@acme.test\"}";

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
    void setUp() {
        jdbcTemplate.update("DELETE FROM app_user");
        jdbcTemplate.update("DELETE FROM tenant");
        when(keycloakClient.createOrganization(anyString(), anyString())).thenReturn("org-1");
        when(keycloakClient.createMemberWithTemporaryPassword(anyString(), anyString(), anyString()))
                .thenAnswer(call -> UUID.randomUUID().toString());
    }

    private static RequestPostProcessor platformAdmin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_platform-admin"));
    }

    @Test
    void createsATenantForAPlatformAdmin() throws Exception {
        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.name").value("Acme"))
                .andExpect(jsonPath("$.adminEmail").value("dana@acme.test"))
                .andExpect(jsonPath("$.temporaryPassword").isNotEmpty());
    }

    @Test
    void rejectsARequestWithoutAToken() throws Exception {
        mockMvc.perform(post(ENDPOINT).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));
        verifyNoInteractions(keycloakClient);
    }

    @Test
    void rejectsACallerWithoutThePlatformAdminRole() throws Exception {
        mockMvc.perform(post(ENDPOINT).with(jwt()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));
        verifyNoInteractions(keycloakClient);
        org.assertj.core.api.Assertions.assertThat(
                jdbcTemplate.queryForObject("SELECT count(*) FROM tenant", Integer.class)).isZero();
    }

    @Test
    void rejectsAnInvalidBody() throws Exception {
        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"adminEmail\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));
        verifyNoInteractions(keycloakClient);
    }

    @Test
    void rejectsATakenNameWithAConflict() throws Exception {
        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());

        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ACME\",\"adminEmail\":\"other@acme.test\"}"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("A tenant with this name already exists."));
    }

    @Test
    void rejectsAnExistingAdminWithAConflict() throws Exception {
        when(keycloakClient.createMemberWithTemporaryPassword(anyString(), anyString(), anyString()))
                .thenThrow(new KeycloakUserAlreadyExistsException("dana@acme.test"));

        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A user with the initial admin email already exists."));
    }

    @Test
    void reportsAnIdentityProviderFailureWithoutItsText() throws Exception {
        when(keycloakClient.createOrganization(anyString(), anyString()))
                .thenThrow(new KeycloakUnavailableException("create organization", "target-1", new RuntimeException("secret detail")));

        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadGateway())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().string(not(containsString("secret detail"))));
    }

    @Test
    void hidesTheTextOfAnUnexpectedFailure() throws Exception {
        when(keycloakClient.createOrganization(anyString(), anyString()))
                .thenThrow(new IllegalStateException("internal boom"));

        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().string(not(containsString("internal boom"))));
    }

    @Test
    void answersAnUnknownPathWithAProblemDetail() throws Exception {
        mockMvc.perform(get("/api/unknown").with(platformAdmin()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void servesTheApiDocsAndHealthWithoutAToken() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/api/platform/tenants")))
                .andExpect(content().string(containsString("bearerAuth")));
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void protectsEveryOtherPathByDefault() throws Exception {
        mockMvc.perform(get("/api/anything")).andExpect(status().isUnauthorized());
    }

    @Test
    void disablesATenantAndRepeatingIsSafe() throws Exception {
        String tenantId = createTenantId();

        mockMvc.perform(post(ENDPOINT + "/" + tenantId + "/disable").with(platformAdmin()))
                .andExpect(status().isNoContent());
        mockMvc.perform(post(ENDPOINT + "/" + tenantId + "/disable").with(platformAdmin()))
                .andExpect(status().isNoContent());

        org.assertj.core.api.Assertions.assertThat(jdbcTemplate.queryForObject(
                "SELECT disabled_at IS NOT NULL FROM tenant WHERE id = ?::uuid", Boolean.class, tenantId)).isTrue();
        verify(keycloakClient, times(2)).disableOrganization("org-1");
    }

    @Test
    void disablingLeavesAnotherTenantUntouched() throws Exception {
        String acme = createTenantId();
        when(keycloakClient.createOrganization(anyString(), anyString())).thenReturn("org-2");
        mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Globex\",\"adminEmail\":\"gus@globex.test\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post(ENDPOINT + "/" + acme + "/disable").with(platformAdmin()))
                .andExpect(status().isNoContent());

        org.assertj.core.api.Assertions.assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM tenant WHERE disabled_at IS NULL AND name = 'Globex'", Integer.class)).isEqualTo(1);
        verify(keycloakClient, never()).disableOrganization("org-2");
    }

    @Test
    void disablingAnUnknownTenantIsNotFound() throws Exception {
        mockMvc.perform(post(ENDPOINT + "/" + UUID.randomUUID() + "/disable").with(platformAdmin()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("The tenant was not found."));
    }

    @Test
    void disablingWithAMalformedIdIsABadRequest() throws Exception {
        mockMvc.perform(post(ENDPOINT + "/not-a-uuid/disable").with(platformAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        verify(keycloakClient, never()).disableOrganization(anyString());
    }

    @Test
    void disablingWithoutATokenIsUnauthorizedAndWithoutTheRoleForbidden() throws Exception {
        String tenantId = createTenantId();

        mockMvc.perform(post(ENDPOINT + "/" + tenantId + "/disable"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"));
        mockMvc.perform(post(ENDPOINT + "/" + tenantId + "/disable").with(jwt()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        verify(keycloakClient, never()).disableOrganization(anyString());
        org.assertj.core.api.Assertions.assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM tenant WHERE disabled_at IS NOT NULL", Integer.class)).isZero();
    }

    @Test
    void aKeycloakFailureWhileDisablingIsABadGatewayAndChangesNothing() throws Exception {
        String tenantId = createTenantId();
        doThrow(new KeycloakUnavailableException("disable organization", "target-1", new RuntimeException("secret detail")))
                .when(keycloakClient).disableOrganization(anyString());

        mockMvc.perform(post(ENDPOINT + "/" + tenantId + "/disable").with(platformAdmin()))
                .andExpect(status().isBadGateway())
                .andExpect(content().string(not(containsString("secret detail"))));

        org.assertj.core.api.Assertions.assertThat(jdbcTemplate.queryForObject(
                "SELECT disabled_at IS NULL FROM tenant WHERE id = ?::uuid", Boolean.class, tenantId)).isTrue();
    }

    private String createTenantId() throws Exception {
        String body = mockMvc.perform(post(ENDPOINT).with(platformAdmin()).contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return body.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
    }
}
