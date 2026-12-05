package com.flowforge.backend.tenant;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.membership.entity.MembershipStatus;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.tenant.entity.Tenant;
import com.flowforge.backend.tenant.entity.TenantStatus;
import com.flowforge.backend.tenant.repository.TenantRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TenantAccessServiceTest {

    @Test
    void rejectsAccessToSuspendedTenantEvenForActiveMembership() {
        TenantRepository tenantRepository = mock(TenantRepository.class);
        MembershipRepository membershipRepository = mock(MembershipRepository.class);
        TenantAccessService service = new TenantAccessService(tenantRepository, membershipRepository);
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Tenant tenant = new Tenant("Example", "example");
        tenant.setStatus(TenantStatus.SUSPENDED);
        TenantMembership membership = mock(TenantMembership.class);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(membershipRepository.findByTenantIdAndUserId(tenantId, userId)).thenReturn(Optional.of(membership));
        when(membership.getStatus()).thenReturn(MembershipStatus.ACTIVE);

        ApiException exception = assertThrows(ApiException.class,
                () -> service.requireActiveTenantMembership(userId, tenantId));

        assertEquals(409, exception.getStatus().value());
        assertEquals("TENANT_INACTIVE", exception.getCode());
    }

    @Test
    void hidesTenantFromUsersWithoutAnActiveMembership() {
        TenantRepository tenantRepository = mock(TenantRepository.class);
        MembershipRepository membershipRepository = mock(MembershipRepository.class);
        TenantAccessService service = new TenantAccessService(tenantRepository, membershipRepository);
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(membershipRepository.findByTenantIdAndUserId(tenantId, userId)).thenReturn(Optional.empty());

        ApiException exception = assertThrows(ApiException.class,
                () -> service.requireActiveMembership(userId, tenantId));

        assertEquals(404, exception.getStatus().value());
    }
}
