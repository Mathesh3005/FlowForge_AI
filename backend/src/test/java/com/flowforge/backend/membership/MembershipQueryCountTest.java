package com.flowforge.backend.membership;

import com.flowforge.backend.audit.service.AuditEventService;

import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.identity.repository.UserRepository;
import com.flowforge.backend.membership.entity.MembershipStatus;
import com.flowforge.backend.membership.repository.CurrentUserMembershipProjection;
import com.flowforge.backend.membership.repository.MembershipListProjection;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.membership.service.MembershipService;
import com.flowforge.backend.rbac.repository.MembershipRoleRepository;
import com.flowforge.backend.rbac.service.RbacService;
import com.flowforge.backend.tenant.repository.TenantRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MembershipQueryCountTest {

    @Test
    void paginatedMembershipListingLoadsUsersAndRolesWithBatchedQueries() {
        MembershipRepository membershipRepository = mock(MembershipRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        RbacService rbacService = mock(RbacService.class);
        MembershipService service = service(membershipRepository, userRepository,
                mock(TenantRepository.class), rbacService);
        UUID tenantId = UUID.randomUUID();
        List<MembershipListProjection> memberships = IntStream.range(0, 3)
                .mapToObj(index -> membershipProjection(tenantId, MembershipStatus.ACTIVE))
                .toList();
        when(membershipRepository.findPageWithUserByTenantId(eq(tenantId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(memberships));
        when(rbacService.roleCodesForTenantMemberships(eq(tenantId), anyCollection())).thenReturn(Map.of());

        service.list(UUID.randomUUID(), tenantId, 0, 20);

        verify(membershipRepository, times(1)).findPageWithUserByTenantId(eq(tenantId), any(Pageable.class));
        verify(userRepository, never()).findById(any(UUID.class));
        verify(rbacService, times(1)).roleCodesForTenantMemberships(eq(tenantId), anyCollection());
    }

    @Test
    void currentUserMembershipsLoadsTenantNamesRolesAndPermissionsWithBatchedQueries() {
        MembershipRepository membershipRepository = mock(MembershipRepository.class);
        TenantRepository tenantRepository = mock(TenantRepository.class);
        RbacService rbacService = mock(RbacService.class);
        MembershipService service = service(membershipRepository, mock(UserRepository.class),
                tenantRepository, rbacService);
        UUID userId = UUID.randomUUID();
        List<CurrentUserMembershipProjection> memberships = List.of(
                currentUserMembership(UUID.randomUUID(), "Tenant one", MembershipStatus.ACTIVE),
                currentUserMembership(UUID.randomUUID(), "Tenant two", MembershipStatus.ACTIVE),
                currentUserMembership(UUID.randomUUID(), "Tenant three", MembershipStatus.INVITED));
        when(membershipRepository.findCurrentUserMemberships(eq(userId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(memberships, PageRequest.of(0, 100), memberships.size()));
        when(rbacService.roleCodesForUserMemberships(eq(userId), anyCollection())).thenReturn(Map.of());
        when(rbacService.permissionCodesForUserMemberships(eq(userId), anyCollection())).thenReturn(Map.of());

        var summaries = service.currentUserMemberships(userId);

        verify(membershipRepository, times(1)).findCurrentUserMemberships(eq(userId), any(Pageable.class));
        verify(tenantRepository, never()).findById(any(UUID.class));
        verify(rbacService, times(1)).roleCodesForUserMemberships(eq(userId), anyCollection());
        verify(rbacService, times(1)).permissionCodesForUserMemberships(eq(userId), anyCollection());
        org.junit.jupiter.api.Assertions.assertEquals(3, summaries.size());
        org.junit.jupiter.api.Assertions.assertEquals(List.of(), summaries.get(2).permissions());
    }

    private static MembershipService service(MembershipRepository membershipRepository,
                                             UserRepository userRepository,
                                             TenantRepository tenantRepository,
                                             RbacService rbacService) {
        return new MembershipService(mock(TenantAccessService.class), membershipRepository,
                mock(MembershipRoleRepository.class), userRepository, tenantRepository, rbacService,
                mock(AuditEventService.class));
    }

    private static MembershipListProjection membershipProjection(UUID tenantId, MembershipStatus status) {
        MembershipListProjection membership = mock(MembershipListProjection.class);
        when(membership.getId()).thenReturn(UUID.randomUUID());
        when(membership.getTenantId()).thenReturn(tenantId);
        when(membership.getUserId()).thenReturn(UUID.randomUUID());
        when(membership.getEmail()).thenReturn("member@example.invalid");
        when(membership.getDisplayName()).thenReturn("Example user");
        when(membership.getStatus()).thenReturn(status);
        return membership;
    }

    private static CurrentUserMembershipProjection currentUserMembership(UUID tenantId, String tenantName,
                                                                         MembershipStatus status) {
        CurrentUserMembershipProjection membership = mock(CurrentUserMembershipProjection.class);
        when(membership.getMembershipId()).thenReturn(UUID.randomUUID());
        when(membership.getTenantId()).thenReturn(tenantId);
        when(membership.getTenantName()).thenReturn(tenantName);
        when(membership.getStatus()).thenReturn(status);
        return membership;
    }
}