package io.github.yolandakok.authservice.authz.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.yolandakok.authservice.authz.dto.CreateTenantRequest;
import io.github.yolandakok.authservice.authz.dto.CreatedTenantResponse;
import io.github.yolandakok.authservice.authz.exception.KeycloakUnavailableException;
import io.github.yolandakok.authservice.authz.exception.TenantNameAlreadyExistsException;
import io.github.yolandakok.authservice.authz.exception.TenantProvisioningException;
import io.github.yolandakok.authservice.authz.keycloak.KeycloakClient;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
 * Runs the create-tenant use case against real PostgreSQL with Keycloak mocked at the {@link KeycloakClient} seam.
 */
@SpringBootTest
@Testcontainers
class TenantServiceIntegrationTest {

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
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM app_user");
        jdbcTemplate.update("DELETE FROM tenant");
        when(keycloakClient.createOrganization(anyString(), anyString()))
                .thenAnswer(call -> "org-" + UUID.randomUUID());
        when(keycloakClient.createMemberWithTemporaryPassword(anyString(), anyString(), anyString()))
                .thenAnswer(call -> UUID.randomUUID().toString());
    }

    @Test
    void storesTheTenantAndItsInitialAdmin() {
        CreatedTenantResponse created = tenantService.createTenant(new CreateTenantRequest("Acme", "dana@acme.test"));

        Map<String, Object> tenant = jdbcTemplate.queryForMap("SELECT * FROM tenant WHERE id = ?", created.id());
        assertThat(tenant.get("name")).isEqualTo("Acme");
        List<Map<String, Object>> users = jdbcTemplate.queryForList("SELECT * FROM app_user");
        assertThat(users).hasSize(1);
        assertThat(users.get(0).get("tenant_id")).isEqualTo(created.id());
        assertThat(users.get(0).get("email")).isEqualTo("dana@acme.test");
        assertThat(users.get(0).get("tenant_admin")).isEqualTo(true);
        verify(keycloakClient).createOrganization(created.id().toString(), "Acme");
    }

    @Test
    void keepsTwoTenantsIndependent() {
        CreatedTenantResponse acme = tenantService.createTenant(new CreateTenantRequest("Acme", "dana@acme.test"));
        CreatedTenantResponse globex = tenantService.createTenant(new CreateTenantRequest("Globex", "gus@globex.test"));

        assertThat(acme.id()).isNotEqualTo(globex.id());
        assertThat(jdbcTemplate.queryForList("SELECT DISTINCT keycloak_organization_id FROM tenant")).hasSize(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM app_user WHERE tenant_id = ?", Integer.class, acme.id())).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM app_user WHERE tenant_id = ?", Integer.class, globex.id())).isEqualTo(1);
    }

    @Test
    void rejectsTheSameNameInAnyLetterCase() {
        tenantService.createTenant(new CreateTenantRequest("Acme", "dana@acme.test"));

        assertThatThrownBy(() -> tenantService.createTenant(new CreateTenantRequest("ACME", "other@acme.test")))
                .isInstanceOf(TenantNameAlreadyExistsException.class);

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM tenant", Integer.class)).isEqualTo(1);
    }

    @Test
    void theDatabaseItselfRefusesTheSameNameInAnyLetterCase() {
        jdbcTemplate.update("INSERT INTO tenant (id, name, keycloak_organization_id, created_at) VALUES (?, 'Acme', 'o1', now())",
                UUID.randomUUID());

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO tenant (id, name, keycloak_organization_id, created_at) VALUES (?, 'ACME', 'o2', now())",
                UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rollsBackAndCleansUpWhenTheDatabaseRejectsTheAdmin() {
        String sharedSubject = UUID.randomUUID().toString();
        when(keycloakClient.createMemberWithTemporaryPassword(anyString(), anyString(), anyString()))
                .thenReturn(sharedSubject);
        tenantService.createTenant(new CreateTenantRequest("Acme", "dana@acme.test"));

        // The same Keycloak subject again violates the user primary key after Keycloak already succeeded.
        assertThatThrownBy(() -> tenantService.createTenant(new CreateTenantRequest("Globex", "gus@globex.test")))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForList("SELECT name FROM tenant", String.class)).containsExactly("Acme");
        verify(keycloakClient).deleteUser(sharedSubject);
    }

    @Test
    void disablingStoresTheTimestampOnlyForThatTenant() {
        CreatedTenantResponse acme = tenantService.createTenant(new CreateTenantRequest("Acme", "dana@acme.test"));
        CreatedTenantResponse globex = tenantService.createTenant(new CreateTenantRequest("Globex", "gus@globex.test"));
        when(keycloakClient.memberIds(organizationId(acme.id()))).thenReturn(List.of("member-1"));

        tenantService.disableTenant(acme.id());

        assertThat(disabledAt(acme.id())).isNotNull();
        assertThat(disabledAt(globex.id())).isNull();
        verify(keycloakClient).disableOrganization(organizationId(acme.id()));
        verify(keycloakClient, never()).disableOrganization(organizationId(globex.id()));
        verify(keycloakClient, times(1)).disableUser(anyString());
    }

    @Test
    void aKeycloakFailureRollsTheDisabledFlagBack() {
        CreatedTenantResponse acme = tenantService.createTenant(new CreateTenantRequest("Acme", "dana@acme.test"));
        doThrow(new KeycloakUnavailableException("disable organization", "target-1", new RuntimeException("down")))
                .when(keycloakClient).disableOrganization(anyString());

        assertThatThrownBy(() -> tenantService.disableTenant(acme.id()))
                .isInstanceOf(TenantProvisioningException.class);

        assertThat(disabledAt(acme.id())).isNull();
    }

    @Test
    void aMemberFailureRollsTheDisabledFlagBack() {
        CreatedTenantResponse acme = tenantService.createTenant(new CreateTenantRequest("Acme", "dana@acme.test"));
        when(keycloakClient.memberIds(organizationId(acme.id()))).thenReturn(List.of("member-1", "member-2"));
        doThrow(new KeycloakUnavailableException("disable user", "member-2", new RuntimeException("down")))
                .when(keycloakClient).disableUser("member-2");

        assertThatThrownBy(() -> tenantService.disableTenant(acme.id()))
                .isInstanceOf(TenantProvisioningException.class);

        assertThat(disabledAt(acme.id())).isNull();
    }

    private Object disabledAt(UUID tenantId) {
        return jdbcTemplate.queryForMap("SELECT disabled_at FROM tenant WHERE id = ?", tenantId).get("disabled_at");
    }

    private String organizationId(UUID tenantId) {
        return jdbcTemplate.queryForObject(
                "SELECT keycloak_organization_id FROM tenant WHERE id = ?", String.class, tenantId);
    }
}
