package io.github.yolandakok.authservice.authz.service;

import io.github.yolandakok.authservice.authz.dto.ApplicationResponse;
import io.github.yolandakok.authservice.authz.dto.RegisterApplicationRequest;
import io.github.yolandakok.authservice.authz.exception.ApplicationClientIdAlreadyExistsException;
import io.github.yolandakok.authservice.authz.exception.ApplicationKeyAlreadyExistsException;
import io.github.yolandakok.authservice.authz.mapper.ApplicationMapper;
import io.github.yolandakok.authservice.authz.model.Application;
import io.github.yolandakok.authservice.authz.repository.ApplicationRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApplicationService {

    private static final Logger LOG = LoggerFactory.getLogger(ApplicationService.class);

    private final ApplicationRepository applicationRepository;
    private final ApplicationMapper applicationMapper;

    public ApplicationService(ApplicationRepository applicationRepository, ApplicationMapper applicationMapper) {
        this.applicationRepository = applicationRepository;
        this.applicationMapper = applicationMapper;
    }

    /**
     * Records an application. Only the row is stored: the Keycloak client is not created and not looked up. The unique
     * constraints are the final guard, so two requests racing for the same key or client id cannot both succeed.
     */
    @Transactional
    public ApplicationResponse register(RegisterApplicationRequest request) {
        String key = request.key();
        String clientId = request.clientId();
        if (applicationRepository.existsByKey(key)) {
            throw new ApplicationKeyAlreadyExistsException(key);
        }
        if (applicationRepository.existsByKeycloakClientId(clientId)) {
            throw new ApplicationClientIdAlreadyExistsException(clientId);
        }
        Application application = applicationRepository.saveAndFlush(
                new Application(UUID.randomUUID(), key, request.name().trim(), clientId));
        LOG.info("Registered application {} with client id {}", key, clientId);
        return applicationMapper.toResponse(application);
    }
}
