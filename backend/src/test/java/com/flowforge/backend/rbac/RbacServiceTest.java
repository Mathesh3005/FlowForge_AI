package com.flowforge.backend.rbac;

import com.flowforge.backend.audit.service.AuditEventService;

import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.rbac.dto.RoleCreateRequest;
import com.flowforge.backend.rbac.entity.Permission;
import com.flowforge.backend.rbac.entity.Role;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anySet;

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
        Set<String> requestedPermissions = Set.of("TENANT_UPDATE", "EMPLOYEE_READ");
        Permission permission = mockPermission("TENANT_UPDATE");
        Permission secondPermission = mockPermission("EMPLOYEE_READ");
        when(fixture.permissionRepository.findByCodeIn(requestedPermissions))
                .thenReturn(List.of(permission, secondPermission));
        when(fixture.membershipRoleRepository.findPermissionCodes(tenantId, membershipId))
                .thenReturn(List.of("TENANT_UPDATE"));

        assertThrows(AccessDeniedException.class,
                () -> fixture.service.createRole(userId, tenantId,
                        new RoleCreateRequest("TENANT_UPDATER", "Tenant updater", requestedPermissions)));
        verify(fixture.membershipRoleRepository, times(1)).findPermissionCodes(tenantId, membershipId);
        verify(fixture.membershipRoleRepository, never())
                .countMembershipPermission(tenantId, membershipId, "TENANT_UPDATE");
        verify(fixture.membershipRoleRepository, never())
                .countMembershipPermission(tenantId, membershipId, "EMPLOYEE_READ");
    }

    @Test
    void tenantRoleInitializationUsesBatchPermissionQueries() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        RbacFixture fixture = new RbacFixture(userId, tenantId, UUID.randomUUID());
        List<Role> roles = List.of("TENANT_ADMIN", "WORKFLOW_ADMIN", "MANAGER", "EMPLOYEE", "AUDITOR")
                .stream().map(code -> {
                    Role role = mock(Role.class);
                    when(role.getCode()).thenReturn(code);
                    when(role.getId()).thenReturn(UUID.randomUUID());
                    return role;
                }).toList();
        when(fixture.roleRepository.findByTenantIdAndCodeIn(org.mockito.ArgumentMatchers.eq(tenantId),
                anyCollection())).thenReturn(roles);
        when(fixture.permissionRepository.findByCodeIn(anySet())).thenReturn(List.of());
        when(fixture.rolePermissionRepository.findPermissionCodesByRoleIds(anyCollection())).thenReturn(List.of());

        fixture.service.initializeTenantRoles(tenantId);

        verify(fixture.roleRepository, times(1)).findByTenantIdAndCodeIn(org.mockito.ArgumentMatchers.eq(tenantId),
                anyCollection());
        verify(fixture.permissionRepository, times(1)).findByCodeIn(anySet());
        verify(fixture.rolePermissionRepository, times(1)).findPermissionCodesByRoleIds(anyCollection());
        verify(fixture.rolePermissionRepository, never()).existsByRoleIdAndPermissionId(
                org.mockito.ArgumentMatchers.any(UUID.class), org.mockito.ArgumentMatchers.any(UUID.class));
    }

    @Test
    void roleListingLoadsAllTenantPermissionsInOneBatch() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        RbacFixture fixture = new RbacFixture(userId, tenantId, UUID.randomUUID());
        List<Role> roles = List.of(mockRole(tenantId, "AUDITOR"), mockRole(tenantId, "EMPLOYEE"),
                mockRole(tenantId, "MANAGER"));
        when(fixture.membershipRoleRepository.countMembershipPermission(tenantId,
                fixture.membershipId, "ROLE_READ")).thenReturn(1L);
        when(fixture.roleRepository.findByTenantIdOrderByCode(tenantId)).thenReturn(roles);
        when(fixture.rolePermissionRepository.findPermissionCodesByTenantId(tenantId)).thenReturn(List.of());

        fixture.service.listRoles(userId, tenantId);

        verify(fixture.rolePermissionRepository, times(1)).findPermissionCodesByTenantId(tenantId);
        roles.forEach(role -> verify(fixture.rolePermissionRepository, never()).findByRoleId(role.getId()));
    }

    @Test
    void permissionGuardsUseTheMembershipAlreadyLoadedByTenantAccess() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        RbacFixture fixture = new RbacFixture(userId, tenantId, UUID.randomUUID());

        fixture.service.requirePermission(userId, tenantId, "ROLE_MANAGE");
        fixture.service.requireTenantAdministrator(userId, tenantId);

        verify(fixture.membershipRepository, never()).findByTenantIdAndUserId(tenantId, userId);
        verify(fixture.membershipRoleRepository, times(1))
                .countMembershipPermission(tenantId, fixture.membershipId, "ROLE_MANAGE");
        verify(fixture.membershipRoleRepository, times(1))
                .countMembershipRole(tenantId, fixture.membershipId, "TENANT_ADMIN");
    }

    private static final class RbacFixture {
        private final TenantAccessService accessService = mock(TenantAccessService.class);
        private final MembershipRepository membershipRepository = mock(MembershipRepository.class);
        private final PermissionRepository permissionRepository = mock(PermissionRepository.class);
        private final MembershipRoleRepository membershipRoleRepository = mock(MembershipRoleRepository.class);
        private final RoleRepository roleRepository = mock(RoleRepository.class);
        private final RolePermissionRepository rolePermissionRepository = mock(RolePermissionRepository.class);
        private final RbacService service;
        private final UUID membershipId;

        private RbacFixture(UUID userId, UUID tenantId, UUID membershipId) {
            this.membershipId = membershipId;
            TenantMembership membership = mock(TenantMembership.class);
            when(accessService.requireActiveTenantMembership(userId, tenantId)).thenReturn(membership);
            when(accessService.requireActiveMembership(userId, tenantId)).thenReturn(membership);
            when(accessService.hasActiveTenantMembership(userId, tenantId)).thenReturn(true);
            when(membershipRepository.findByTenantIdAndUserId(tenantId, userId)).thenReturn(Optional.of(membership));
            when(membership.getId()).thenReturn(membershipId);
            when(membershipRoleRepository.countMembershipPermission(tenantId, membershipId, "ROLE_MANAGE"))
                    .thenReturn(1L);
            when(membershipRoleRepository.countMembershipRole(tenantId, membershipId, "TENANT_ADMIN"))
                    .thenReturn(1L);
            when(roleRepository.existsByTenantIdAndCode(tenantId, "REPORT_VIEWER")).thenReturn(false);
            when(roleRepository.existsByTenantIdAndCode(tenantId, "TENANT_UPDATER")).thenReturn(false);
            service = new RbacService(accessService, membershipRepository, roleRepository, permissionRepository,
                    membershipRoleRepository, rolePermissionRepository, mock(AuditEventService.class));
        }
    }

    private static Permission mockPermission(String code) {
        Permission permission = mock(Permission.class);
        when(permission.getCode()).thenReturn(code);
        return permission;
    }

    private static Role mockRole(UUID tenantId, String code) {
        Role role = mock(Role.class);
        when(role.getId()).thenReturn(UUID.randomUUID());
        when(role.getTenantId()).thenReturn(tenantId);
        when(role.getCode()).thenReturn(code);
        when(role.getName()).thenReturn(code);
        return role;
    }
}
