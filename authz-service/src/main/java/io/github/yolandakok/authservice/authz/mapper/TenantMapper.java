package io.github.yolandakok.authservice.authz.mapper;

import io.github.yolandakok.authservice.authz.dto.CreatedTenantResponse;
import io.github.yolandakok.authservice.authz.model.Tenant;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface TenantMapper {

    CreatedTenantResponse toResponse(Tenant tenant, String adminEmail, String temporaryPassword);
}
