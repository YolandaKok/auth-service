package io.github.yolandakok.authservice.authz.mapper;

import io.github.yolandakok.authservice.authz.dto.ApplicationResponse;
import io.github.yolandakok.authservice.authz.model.Application;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ApplicationMapper {

    @Mapping(target = "clientId", source = "keycloakClientId")
    ApplicationResponse toResponse(Application application);
}
