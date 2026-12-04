package io.github.yolandakok.authservice.authz.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.yolandakok.authservice.authz.exception.ApplicationNotFoundException;
import io.github.yolandakok.authservice.authz.exception.TenantNotFoundException;
import io.github.yolandakok.authservice.authz.model.Application;
import io.github.yolandakok.authservice.authz.repository.ApplicationRepository;
import io.github.yolandakok.authservice.authz.repository.TenantApplicationRepository;
import io.github.yolandakok.authservice.authz.repository.TenantRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TenantApplicationServiceTest {

    @Mock
    private TenantRepository tenantRepository;
    @Mock
    private ApplicationRepository applicationRepository;
    @Mock
    private TenantApplicationRepository tenantApplicationRepository;

    @InjectMocks
    private TenantApplicationService service;

    private final UUID tenantId = UUID.randomUUID();
    private final Application billing = new Application(UUID.randomUUID(), "billing", "Billing", "billing-client");

    @Test
    void enablesTheApplicationForTheTenant() {
        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(applicationRepository.findByKey("billing")).thenReturn(Optional.of(billing));
        when(tenantApplicationRepository.enable(tenantId, billing.getId())).thenReturn(1);

        service.enable(tenantId, "billing");

        verify(tenantApplicationRepository).enable(tenantId, billing.getId());
    }

    @Test
    void enablingAgainIsNotAnError() {
        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(applicationRepository.findByKey("billing")).thenReturn(Optional.of(billing));
        when(tenantApplicationRepository.enable(tenantId, billing.getId())).thenReturn(0);

        service.enable(tenantId, "billing");

        verify(tenantApplicationRepository).enable(tenantId, billing.getId());
    }

    @Test
    void disablesOnlyTheEnablement() {
        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(applicationRepository.findByKey("billing")).thenReturn(Optional.of(billing));
        when(tenantApplicationRepository.disable(tenantId, billing.getId())).thenReturn(1);

        service.disable(tenantId, "billing");

        verify(tenantApplicationRepository).disable(tenantId, billing.getId());
    }

    @Test
    void refusesAnUnknownTenantAndNamesIt() {
        when(tenantRepository.existsById(tenantId)).thenReturn(false);

        assertThatThrownBy(() -> service.enable(tenantId, "billing"))
                .isInstanceOf(TenantNotFoundException.class)
                .hasMessageContaining(tenantId.toString());
        verify(tenantApplicationRepository, never()).enable(tenantId, billing.getId());
    }

    @Test
    void refusesAnUnknownApplicationAndNamesIt() {
        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(applicationRepository.findByKey("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.disable(tenantId, "nope"))
                .isInstanceOf(ApplicationNotFoundException.class)
                .hasMessageContaining("nope");
    }
}
