package io.github.yolandakok.authservice.authz.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import io.github.yolandakok.authservice.authz.exception.TenantAccessDeniedException;
import io.github.yolandakok.authservice.authz.model.AppUser;
import io.github.yolandakok.authservice.authz.model.Tenant;
import io.github.yolandakok.authservice.authz.repository.AppUserRepository;
import io.github.yolandakok.authservice.authz.repository.TenantRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TenantContextResolverTest {

    private static final UUID TENANT_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private TenantRepository tenantRepository;
    @Mock
    private AppUserRepository appUserRepository;

    private final TenantContext tenantContext = new TenantContext();
    private TenantContextResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new TenantContextResolver(tenantRepository, appUserRepository, tenantContext);
    }

    @Test
    void resolvesTheTenantAndTheUserFromTheToken() {
        activeTenant();
        when(appUserRepository.findCurrentTenantUser(USER_ID))
                .thenReturn(Optional.of(new AppUser(USER_ID, TENANT_ID, "dana@acme.test", true)));

        boolean tenantAdmin = resolver.resolve(List.of(TENANT_ID.toString()), USER_ID.toString());

        assertThat(tenantAdmin).isTrue();
        assertThat(tenantContext.requireTenantId()).isEqualTo(TENANT_ID);
        assertThat(tenantContext.getSubject()).isEqualTo(USER_ID.toString());
        assertThat(tenantContext.isTenantAdmin()).isTrue();
    }

    @Test
    void aMemberIsNotATenantAdmin() {
        activeTenant();
        when(appUserRepository.findCurrentTenantUser(USER_ID))
                .thenReturn(Optional.of(new AppUser(USER_ID, TENANT_ID, "sam@acme.test", false)));

        assertThat(resolver.resolve(Set.of(TENANT_ID.toString()), USER_ID.toString())).isFalse();
        assertThat(tenantContext.isTenantAdmin()).isFalse();
    }

    @Test
    void deniesAMissingOrEmptyClaim() {
        assertThatThrownBy(() -> resolver.resolve(null, USER_ID.toString()))
                .isInstanceOf(TenantAccessDeniedException.class).hasMessageContaining("holds 0");
        assertThatThrownBy(() -> resolver.resolve(List.of(), USER_ID.toString()))
                .isInstanceOf(TenantAccessDeniedException.class);
    }

    @Test
    void deniesSeveralAliasesAndNamesTheCount() {
        assertThatThrownBy(() -> resolver.resolve(List.of(TENANT_ID.toString(), UUID.randomUUID().toString()),
                USER_ID.toString()))
                .isInstanceOf(TenantAccessDeniedException.class).hasMessageContaining("holds 2");
    }

    @Test
    void deniesAClaimThatIsNotAnArrayOrNotAUuid() {
        assertThatThrownBy(() -> resolver.resolve(TENANT_ID.toString(), USER_ID.toString()))
                .isInstanceOf(TenantAccessDeniedException.class);
        assertThatThrownBy(() -> resolver.resolve(List.of("acme"), USER_ID.toString()))
                .isInstanceOf(TenantAccessDeniedException.class).hasMessageContaining("'acme'");
    }

    @Test
    void deniesAnUnknownTenant() {
        when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> resolver.resolve(List.of(TENANT_ID.toString()), USER_ID.toString()))
                .isInstanceOf(TenantAccessDeniedException.class).hasMessageContaining(TENANT_ID.toString());
    }

    @Test
    void deniesADisabledTenant() {
        Tenant tenant = new Tenant(TENANT_ID, "Acme", "org-1");
        tenant.disable(Instant.now());
        when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.of(tenant));

        assertThatThrownBy(() -> resolver.resolve(List.of(TENANT_ID.toString()), USER_ID.toString()))
                .isInstanceOf(TenantAccessDeniedException.class).hasMessageContaining("disabled");
    }

    @Test
    void deniesASubjectWithoutAUserRowOrThatIsNotAUuid() {
        activeTenant();
        when(appUserRepository.findCurrentTenantUser(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> resolver.resolve(List.of(TENANT_ID.toString()), USER_ID.toString()))
                .isInstanceOf(TenantAccessDeniedException.class).hasMessageContaining(USER_ID.toString());
        assertThatThrownBy(() -> resolver.resolve(List.of(TENANT_ID.toString()), "not-a-uuid"))
                .isInstanceOf(TenantAccessDeniedException.class).hasMessageContaining("'not-a-uuid'");
    }

    private void activeTenant() {
        when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.of(new Tenant(TENANT_ID, "Acme", "org-1")));
    }
}
