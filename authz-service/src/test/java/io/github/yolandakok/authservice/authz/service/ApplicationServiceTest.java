package io.github.yolandakok.authservice.authz.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.yolandakok.authservice.authz.dto.ApplicationResponse;
import io.github.yolandakok.authservice.authz.dto.RegisterApplicationRequest;
import io.github.yolandakok.authservice.authz.exception.ApplicationClientIdAlreadyExistsException;
import io.github.yolandakok.authservice.authz.exception.ApplicationKeyAlreadyExistsException;
import io.github.yolandakok.authservice.authz.mapper.ApplicationMapper;
import io.github.yolandakok.authservice.authz.model.Application;
import io.github.yolandakok.authservice.authz.repository.ApplicationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ApplicationServiceTest {

    @Mock
    private ApplicationRepository applicationRepository;

    @Spy
    private ApplicationMapper applicationMapper = Mappers.getMapper(ApplicationMapper.class);

    @InjectMocks
    private ApplicationService applicationService;

    private final RegisterApplicationRequest request =
            new RegisterApplicationRequest("billing", "  Billing  ", "billing-client");

    @Test
    void storesTheApplicationAndReturnsIt() {
        when(applicationRepository.saveAndFlush(any(Application.class))).thenAnswer(call -> call.getArgument(0));

        ApplicationResponse response = applicationService.register(request);

        ArgumentCaptor<Application> stored = ArgumentCaptor.forClass(Application.class);
        verify(applicationRepository).saveAndFlush(stored.capture());
        assertThat(stored.getValue().getKey()).isEqualTo("billing");
        assertThat(stored.getValue().getName()).isEqualTo("Billing");
        assertThat(stored.getValue().getKeycloakClientId()).isEqualTo("billing-client");
        assertThat(response.id()).isEqualTo(stored.getValue().getId());
        assertThat(response.key()).isEqualTo("billing");
        assertThat(response.name()).isEqualTo("Billing");
        assertThat(response.clientId()).isEqualTo("billing-client");
    }

    @Test
    void refusesATakenKeyAndNamesIt() {
        when(applicationRepository.existsByKey("billing")).thenReturn(true);

        assertThatThrownBy(() -> applicationService.register(request))
                .isInstanceOf(ApplicationKeyAlreadyExistsException.class)
                .hasMessageContaining("billing");
        verify(applicationRepository, never()).saveAndFlush(any());
    }

    @Test
    void refusesATakenClientIdAndNamesIt() {
        when(applicationRepository.existsByKeycloakClientId("billing-client")).thenReturn(true);

        assertThatThrownBy(() -> applicationService.register(request))
                .isInstanceOf(ApplicationClientIdAlreadyExistsException.class)
                .hasMessageContaining("billing-client");
        verify(applicationRepository, never()).saveAndFlush(any());
    }
}
