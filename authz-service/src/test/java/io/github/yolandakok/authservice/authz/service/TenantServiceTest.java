package io.github.yolandakok.authservice.authz.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.yolandakok.authservice.authz.dto.CreateTenantRequest;
import io.github.yolandakok.authservice.authz.dto.CreatedTenantResponse;
import io.github.yolandakok.authservice.authz.exception.KeycloakUnavailableException;
import io.github.yolandakok.authservice.authz.exception.KeycloakUserAlreadyExistsException;
import io.github.yolandakok.authservice.authz.exception.TenantAdminAlreadyExistsException;
import io.github.yolandakok.authservice.authz.exception.TenantNameAlreadyExistsException;
import io.github.yolandakok.authservice.authz.exception.TenantNotFoundException;
import io.github.yolandakok.authservice.authz.exception.TenantProvisioningException;
import io.github.yolandakok.authservice.authz.keycloak.KeycloakClient;
import io.github.yolandakok.authservice.authz.mapper.TenantMapperImpl;
import io.github.yolandakok.authservice.authz.model.AppUser;
import io.github.yolandakok.authservice.authz.model.Tenant;
import io.github.yolandakok.authservice.authz.repository.AppUserRepository;
import io.github.yolandakok.authservice.authz.repository.TenantRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class TenantServiceTest {

    private static final String ORGANIZATION_ID = "org-1";
    private static final String PASSWORD = "Temporary-Password-1234";
    private static final UUID SUBJECT = UUID.randomUUID();
    private static final UUID TENANT_ID = UUID.randomUUID();

    @Mock
    private TenantRepository tenantRepository;
    @Mock
    private AppUserRepository appUserRepository;
    @Mock
    private KeycloakClient keycloakClient;
    @Mock
    private TemporaryPasswordGenerator passwordGenerator;
    @Mock
    private TenantContext tenantContext;

    private TenantService service;

    @BeforeEach
    void setUp() {
        service = new TenantService(
                tenantRepository, appUserRepository, keycloakClient, passwordGenerator, new TenantMapperImpl(),
                tenantContext);
    }

    @Test
    void createsTheTenantTheOrganizationAndTheInitialAdmin() {
        givenFreeNameAndPassword();
        when(keycloakClient.createOrganization(anyString(), eq("Acme"))).thenReturn(ORGANIZATION_ID);
        when(keycloakClient.createMemberWithTemporaryPassword(ORGANIZATION_ID, "dana@acme.test", PASSWORD))
                .thenReturn(SUBJECT.toString());
        when(tenantRepository.saveAndFlush(any(Tenant.class))).thenAnswer(call -> call.getArgument(0));

        CreatedTenantResponse response = service.createTenant(new CreateTenantRequest("  Acme ", " Dana@Acme.TEST "));

        ArgumentCaptor<String> alias = ArgumentCaptor.forClass(String.class);
        verify(keycloakClient).createOrganization(alias.capture(), eq("Acme"));
        assertThat(alias.getValue()).isEqualTo(response.id().toString());
        ArgumentCaptor<Tenant> tenant = ArgumentCaptor.forClass(Tenant.class);
        verify(tenantRepository).saveAndFlush(tenant.capture());
        assertThat(tenant.getValue().getId()).isEqualTo(response.id());
        assertThat(tenant.getValue().getKeycloakOrganizationId()).isEqualTo(ORGANIZATION_ID);
        ArgumentCaptor<AppUser> admin = ArgumentCaptor.forClass(AppUser.class);
        verify(appUserRepository).saveAndFlush(admin.capture());
        assertThat(admin.getValue().getId()).isEqualTo(SUBJECT);
        assertThat(admin.getValue().getTenantId()).isEqualTo(response.id());
        assertThat(admin.getValue().getEmail()).isEqualTo("dana@acme.test");
        assertThat(admin.getValue().isTenantAdmin()).isTrue();
        assertThat(response.name()).isEqualTo("Acme");
        assertThat(response.adminEmail()).isEqualTo("dana@acme.test");
        assertThat(response.temporaryPassword()).isEqualTo(PASSWORD);
        verify(keycloakClient, never()).deleteOrganization(anyString());
        verify(keycloakClient, never()).deleteUser(anyString());
    }

    @Test
    void rejectsATakenNameBeforeCallingKeycloak() {
        when(tenantRepository.existsByNameIgnoreCase("Acme")).thenReturn(true);

        assertThatThrownBy(() -> service.createTenant(new CreateTenantRequest("Acme", "dana@acme.test")))
                .isInstanceOf(TenantNameAlreadyExistsException.class);

        verifyNoInteractions(keycloakClient, appUserRepository);
    }

    @Test
    void rejectsAnExistingAdminAndRemovesTheOrganization() {
        givenFreeNameAndPassword();
        when(keycloakClient.createOrganization(anyString(), anyString())).thenReturn(ORGANIZATION_ID);
        when(keycloakClient.createMemberWithTemporaryPassword(anyString(), anyString(), anyString()))
                .thenThrow(new KeycloakUserAlreadyExistsException("dana@acme.test"));

        assertThatThrownBy(() -> service.createTenant(new CreateTenantRequest("Acme", "dana@acme.test")))
                .isInstanceOf(TenantAdminAlreadyExistsException.class);

        verify(keycloakClient).deleteOrganization(ORGANIZATION_ID);
        verify(keycloakClient, never()).deleteUser(anyString());
        verify(tenantRepository, never()).saveAndFlush(any());
    }

    @Test
    void reportsAnUnavailableKeycloakWithoutCreatingRows() {
        givenFreeNameAndPassword();
        when(keycloakClient.createOrganization(anyString(), anyString()))
                .thenThrow(new KeycloakUnavailableException("create organization", "target-1", new RuntimeException("secret detail")));

        assertThatThrownBy(() -> service.createTenant(new CreateTenantRequest("Acme", "dana@acme.test")))
                .isInstanceOf(TenantProvisioningException.class)
                .hasMessageContaining("creation").hasMessageContaining("Acme");

        verify(keycloakClient, never()).deleteOrganization(anyString());
        verify(tenantRepository, never()).saveAndFlush(any());
    }

    @Test
    void removesTheOrganizationWhenCreatingTheUserFails() {
        givenFreeNameAndPassword();
        when(keycloakClient.createOrganization(anyString(), anyString())).thenReturn(ORGANIZATION_ID);
        when(keycloakClient.createMemberWithTemporaryPassword(anyString(), anyString(), anyString()))
                .thenThrow(new KeycloakUnavailableException("create user", "target-1", new RuntimeException()));

        assertThatThrownBy(() -> service.createTenant(new CreateTenantRequest("Acme", "dana@acme.test")))
                .isInstanceOf(TenantProvisioningException.class);

        verify(keycloakClient).deleteOrganization(ORGANIZATION_ID);
        verify(keycloakClient, never()).deleteUser(anyString());
    }

    @Test
    void removesTheUserAndTheOrganizationWhenTheDatabaseFails() {
        givenFreeNameAndPassword();
        when(keycloakClient.createOrganization(anyString(), anyString())).thenReturn(ORGANIZATION_ID);
        when(keycloakClient.createMemberWithTemporaryPassword(anyString(), anyString(), anyString()))
                .thenReturn(SUBJECT.toString());
        DataIntegrityViolationException databaseFailure = new DataIntegrityViolationException("constraint");
        when(tenantRepository.saveAndFlush(any(Tenant.class))).thenThrow(databaseFailure);

        assertThatThrownBy(() -> service.createTenant(new CreateTenantRequest("Acme", "dana@acme.test")))
                .isSameAs(databaseFailure);

        verify(keycloakClient).deleteUser(SUBJECT.toString());
        verify(keycloakClient).deleteOrganization(ORGANIZATION_ID);
    }

    @Test
    void theOriginalFailureSurvivesAFailingCleanup() {
        givenFreeNameAndPassword();
        when(keycloakClient.createOrganization(anyString(), anyString())).thenReturn(ORGANIZATION_ID);
        when(keycloakClient.createMemberWithTemporaryPassword(anyString(), anyString(), anyString()))
                .thenReturn(SUBJECT.toString());
        DataIntegrityViolationException databaseFailure = new DataIntegrityViolationException("constraint");
        when(tenantRepository.saveAndFlush(any(Tenant.class))).thenThrow(databaseFailure);
        doThrow(new IllegalStateException("cleanup user")).when(keycloakClient).deleteUser(anyString());
        doThrow(new IllegalStateException("cleanup organization")).when(keycloakClient).deleteOrganization(anyString());

        assertThatThrownBy(() -> service.createTenant(new CreateTenantRequest("Acme", "dana@acme.test")))
                .isSameAs(databaseFailure);

        verify(keycloakClient).deleteUser(SUBJECT.toString());
        verify(keycloakClient).deleteOrganization(ORGANIZATION_ID);
    }

    @Test
    void disablesTheTenantItsOrganizationAndItsUsers() {
        Tenant tenant = new Tenant(TENANT_ID, "Acme", ORGANIZATION_ID);
        when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.of(tenant));
        UUID second = UUID.randomUUID();
        when(keycloakClient.memberIds(ORGANIZATION_ID)).thenReturn(List.of(SUBJECT.toString(), second.toString()));

        service.disableTenant(TENANT_ID);

        assertThat(tenant.isDisabled()).isTrue();
        verify(tenantRepository).saveAndFlush(tenant);
        verify(keycloakClient).disableOrganization(ORGANIZATION_ID);
        verify(keycloakClient).disableUser(SUBJECT.toString());
        verify(keycloakClient).disableUser(second.toString());
    }

    @Test
    void disablingAgainKeepsTheFirstTimestampAndCallsKeycloakAgain() {
        Tenant tenant = new Tenant(TENANT_ID, "Acme", ORGANIZATION_ID);
        when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.of(tenant));
        when(keycloakClient.memberIds(ORGANIZATION_ID)).thenReturn(List.of());

        service.disableTenant(TENANT_ID);
        Instant first = tenant.getDisabledAt();
        service.disableTenant(TENANT_ID);

        assertThat(tenant.getDisabledAt()).isEqualTo(first);
        verify(keycloakClient, times(2)).disableOrganization(ORGANIZATION_ID);
    }

    @Test
    void disablingAnUnknownTenantFailsAndTouchesNothing() {
        when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.disableTenant(TENANT_ID))
                .isInstanceOf(TenantNotFoundException.class)
                .hasMessageContaining(TENANT_ID.toString());

        verifyNoInteractions(keycloakClient);
    }

    @Test
    void aKeycloakFailureWhileDisablingIsReportedAsAProvisioningFailure() {
        Tenant tenant = new Tenant(TENANT_ID, "Acme", ORGANIZATION_ID);
        when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.of(tenant));
        doThrow(new KeycloakUnavailableException("disable organization", "target-1", new RuntimeException("x")))
                .when(keycloakClient).disableOrganization(ORGANIZATION_ID);

        assertThatThrownBy(() -> service.disableTenant(TENANT_ID))
                .isInstanceOf(TenantProvisioningException.class)
                .hasMessageContaining("disable")
                .hasMessageContaining(TENANT_ID.toString());
    }

    @Test
    void aFailureWhileDisablingASecondMemberIsReportedAsAProvisioningFailure() {
        Tenant tenant = new Tenant(TENANT_ID, "Acme", ORGANIZATION_ID);
        when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.of(tenant));
        when(keycloakClient.memberIds(ORGANIZATION_ID)).thenReturn(List.of("user-1", "user-2"));
        doNothing().doThrow(new KeycloakUnavailableException("disable user", "user-2", new RuntimeException("x")))
                .when(keycloakClient).disableUser(anyString());

        assertThatThrownBy(() -> service.disableTenant(TENANT_ID))
                .isInstanceOf(TenantProvisioningException.class)
                .hasMessageContaining(TENANT_ID.toString());

        verify(keycloakClient).disableUser("user-1");
    }

    private void givenFreeNameAndPassword() {
        when(tenantRepository.existsByNameIgnoreCase(anyString())).thenReturn(false);
        when(passwordGenerator.generate()).thenReturn(PASSWORD);
    }
}
