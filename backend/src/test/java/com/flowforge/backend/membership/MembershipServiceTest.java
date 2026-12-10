package com.flowforge.backend.membership;

import com.flowforge.backend.audit.service.AuditEventService;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.entity.UserStatus;
import com.flowforge.backend.identity.repository.UserRepository;
import com.flowforge.backend.membership.dto.InviteMembershipRequest;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.membership.service.MembershipService;
import com.flowforge.backend.rbac.repository.MembershipRoleRepository;
import com.flowforge.backend.rbac.service.RbacService;
import com.flowforge.backend.tenant.repository.TenantRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MembershipServiceTest {

    @Test
    void rejectsDuplicateMembershipBeforeCreatingAnInvitation() {
        TenantAccessService tenantAccessService = mock(TenantAccessService.class);
        MembershipRepository membershipRepository = mock(MembershipRepository.class);
        MembershipRoleRepository membershipRoleRepository = mock(MembershipRoleRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        TenantRepository tenantRepository = mock(TenantRepository.class);
        RbacService rbacService = mock(RbacService.class);
        MembershipService service = new MembershipService(tenantAccessService, membershipRepository,
                membershipRoleRepository, userRepository, tenantRepository, rbacService,
                mock(AuditEventService.class));
        UUID actorId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String email = "member@example.com";
        TenantMembership actor = mock(TenantMembership.class);
        User user = mock(User.class);

        when(tenantAccessService.requireActiveTenantMembership(actorId, tenantId)).thenReturn(actor);
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        when(user.getStatus()).thenReturn(UserStatus.ACTIVE);
        when(user.isEmailVerified()).thenReturn(true);
        when(user.getId()).thenReturn(userId);
        when(membershipRepository.findByTenantIdAndUserId(tenantId, userId))
                .thenReturn(Optional.of(mock(TenantMembership.class)));

        ApiException exception = assertThrows(ApiException.class,
                () -> service.invite(actorId, tenantId, new InviteMembershipRequest(email)));

        assertEquals(409, exception.getStatus().value());
        assertEquals("MEMBERSHIP_ALREADY_EXISTS", exception.getCode());
    }
}
