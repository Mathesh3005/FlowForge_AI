package com.flowforge.backend.rbac;

import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.rbac.dto.RoleCreateRequest;
import com.flowforge.backend.rbac.entity.Permission;
import com.flowforge.backend.rbac.repository.MembershipRoleRepository;
import com.flowforge.backend.rbac.repository.PermissionRepository;
import com.flowforge.backend.rbac.repository.RolePermissionRepository;
import com.flowforge.backend.rbac.repository.RoleRepository;
import com.flowforge.backend.rbac.service.RbacService;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RbacServiceTest {

    @Test
    void rejectsUnknownPermissions() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        RbacFixture fixture = new RbacFixture(userId, tenantId, membershipId);
        when(fixture.permissionRepository.findByCodeIn(Set.of("NOT_A_PERMISSION"))).thenReturn(List.of());

        assertThrows(ApiException.class,
                () -> fixture.service.createRole(userId, tenantId,
                        new RoleCreateRequest("REPORT_VIEWER", "Report viewer", Set.of("NOT_A_PERMISSION"))));
    }

    @Test
    void preventsRoleCreationWithPermissionsTheActorDoesNotHold() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        RbacFixture fixture = new RbacFixture(userId, tenantId, membershipId);
        Permission permission = mock(Permission.class);
        when(permission.getCode()).thenReturn("TENANT_UPDATE");
        when(fixture.permissionRepository.findByCodeIn(Set.of("TENANT_UPDATE"))).thenReturn(List.of(permission));
        when(fixture.membershipRoleRepository.countMembershipPermission(tenantId, membershipId, "TENANT_UPDATE"))
                .thenReturn(0L);

        assertThrows(AccessDeniedException.class,
                () -> fixture.service.createRole(userId, tenantId,
                        new RoleCreateRequest("TENANT_UPDATER", "Tenant updater", Set.of("TENANT_UPDATE"))));
    }

    private static final class RbacFixture {
        private final PermissionRepository permissionRepository = mock(PermissionRepository.class);
        private final MembershipRoleRepository membershipRoleRepository = mock(MembershipRoleRepository.class);
        private final RbacService service;

        private RbacFixture(UUID userId, UUID tenantId, UUID membershipId) {
            TenantAccessService accessService = mock(TenantAccessService.class);
            MembershipRepository membershipRepository = mock(MembershipRepository.class);
            RoleRepository roleRepository = mock(RoleRepository.class);
            RolePermissionRepository rolePermissionRepository = mock(RolePermissionRepository.class);
            TenantMembership membership = mock(TenantMembership.class);
            when(accessService.requireActiveTenantMembership(userId, tenantId)).thenReturn(membership);
            when(accessService.hasActiveTenantMembership(userId, tenantId)).thenReturn(true);
            when(membershipRepository.findByTenantIdAndUserId(tenantId, userId)).thenReturn(Optional.of(membership));
            when(membership.getId()).thenReturn(membershipId);
            when(membershipRoleRepository.countMembershipPermission(tenantId, membershipId, "ROLE_MANAGE"))
                    .thenReturn(1L);
            when(roleRepository.existsByTenantIdAndCode(tenantId, "REPORT_VIEWER")).thenReturn(false);
            when(roleRepository.existsByTenantIdAndCode(tenantId, "TENANT_UPDATER")).thenReturn(false);
            service = new RbacService(accessService, membershipRepository, roleRepository, permissionRepository,
                    membershipRoleRepository, rolePermissionRepository);
        }
    }
}
