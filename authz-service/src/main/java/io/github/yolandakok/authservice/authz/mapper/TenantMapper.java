package io.github.yolandakok.authservice.authz.mapper;

import io.github.yolandakok.authservice.authz.dto.CreatedTenantResponse;
import io.github.yolandakok.authservice.authz.dto.MeResponse;
import io.github.yolandakok.authservice.authz.model.Tenant;
import io.github.yolandakok.authservice.authz.service.TenantContext;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface TenantMapper {

    CreatedTenantResponse toResponse(Tenant tenant, String adminEmail, String temporaryPassword);

    @Mapping(target = "tenantId", source = "tenant.id")
    @Mapping(target = "tenantName", source = "tenant.name")
    @Mapping(target = "subject", source = "context.subject")
    @Mapping(target = "tenantAdmin", source = "context.tenantAdmin")
    MeResponse toMe(Tenant tenant, TenantContext context);
}
