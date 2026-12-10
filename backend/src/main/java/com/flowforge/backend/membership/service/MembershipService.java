package com.flowforge.backend.membership.service;

import com.flowforge.backend.audit.service.AuditEventService;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.identity.entity.User;
import com.flowforge.backend.identity.entity.UserStatus;
import com.flowforge.backend.identity.repository.UserRepository;
import com.flowforge.backend.identity.dto.CurrentUserResponse;
import com.flowforge.backend.membership.dto.InviteMembershipRequest;
import com.flowforge.backend.membership.dto.MembershipResponse;
import com.flowforge.backend.membership.entity.MembershipStatus;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.membership.repository.CurrentUserMembershipProjection;
import com.flowforge.backend.membership.repository.MembershipListProjection;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.rbac.repository.MembershipRoleRepository;
import com.flowforge.backend.rbac.service.RbacService;
import com.flowforge.backend.tenant.repository.TenantRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class MembershipService {

    private final TenantAccessService tenantAccessService;
    private final MembershipRepository membershipRepository;
    private final MembershipRoleRepository membershipRoleRepository;
    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final RbacService rbacService;
    private final AuditEventService auditEventService;

    public MembershipService(TenantAccessService tenantAccessService, MembershipRepository membershipRepository,
                             MembershipRoleRepository membershipRoleRepository, UserRepository userRepository,
                             TenantRepository tenantRepository, RbacService rbacService,
                             AuditEventService auditEventService) {
        this.tenantAccessService = tenantAccessService;
        this.membershipRepository = membershipRepository;
        this.membershipRoleRepository = membershipRoleRepository;
        this.userRepository = userRepository;
        this.tenantRepository = tenantRepository;
        this.rbacService = rbacService;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public MembershipResponse invite(UUID actorUserId, UUID tenantId, InviteMembershipRequest request) {
        TenantMembership actor = tenantAccessService.requireActiveTenantMembership(actorUserId, tenantId);
        rbacService.requirePermission(actorUserId, tenantId, "MEMBERSHIP_MANAGE");
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmail(email).filter(candidate -> candidate.getStatus() == UserStatus.ACTIVE
                        && candidate.isEmailVerified())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND",
                        "An active registered user with that email was not found."));
        if (membershipRepository.findByTenantIdAndUserId(tenantId, user.getId()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "MEMBERSHIP_ALREADY_EXISTS",
                    "A membership already exists for that user and tenant.");
        }
        try {
            TenantMembership membership = membershipRepository.saveAndFlush(
                    new TenantMembership(tenantId, user.getId(), MembershipStatus.INVITED));
            rbacService.assignDefaultEmployeeRole(tenantId, membership.getId(), actor.getId());
            auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(), "MEMBERSHIP_INVITED",
                    "TENANT_MEMBERSHIP", membership.getId(), Map.of("membershipStatus", MembershipStatus.INVITED.name()));
            return toResponse(membership, user);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "MEMBERSHIP_ALREADY_EXISTS",
                    "A membership already exists for that user and tenant.", exception);
        }
    }

    @Transactional
    public MembershipResponse accept(UUID userId, UUID tenantId, UUID membershipId) {
        tenantAccessService.requireTenant(tenantId);
        var tenant = tenantRepository.findById(tenantId).orElseThrow();
        if (tenant.getStatus() != com.flowforge.backend.tenant.entity.TenantStatus.ACTIVE) {
            throw new ApiException(HttpStatus.CONFLICT, "TENANT_INACTIVE", "The tenant is not active.");
        }
        TenantMembership membership = membershipRepository.findByTenantIdAndId(tenantId, membershipId)
                .orElseThrow(MembershipService::notFound);
        if (!membership.getUserId().equals(userId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested resource was not found.");
        }
        if (membership.getStatus() != MembershipStatus.INVITED) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_MEMBERSHIP_STATUS",
                    "Only an invited membership can be accepted.");
        }
        User user = userRepository.findByIdForUpdate(userId).orElseThrow(MembershipService::notFound);
        if (user.getStatus() != UserStatus.ACTIVE || !user.isEmailVerified()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED",
                    "Verify your email address before accepting a tenant invitation.");
        }
        membership.accept();
        TenantMembership acceptedMembership = membershipRepository.save(membership);
        auditEventService.recordUserEvent(tenantId, userId, acceptedMembership.getId(), "INVITATION_ACCEPTED",
                "TENANT_MEMBERSHIP", acceptedMembership.getId(), Map.of("membershipStatus", MembershipStatus.ACTIVE.name()));
        return toResponse(acceptedMembership, user);
    }

    @Transactional(readOnly = true)
    public PageResponse<MembershipResponse> list(UUID actorUserId, UUID tenantId, int page, int size) {
        validatePage(page, size);
        rbacService.requirePermission(actorUserId, tenantId, "MEMBERSHIP_READ");
        var membershipPage = membershipRepository.findPageWithUserByTenantId(tenantId,
                PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "createdAt")));
        List<UUID> membershipIds = membershipPage.getContent().stream().map(MembershipListProjection::getId).toList();
        Map<UUID, List<String>> rolesByMembership = membershipIds.isEmpty() ? Map.of()
                : rbacService.roleCodesForTenantMemberships(tenantId, membershipIds);
        return PageResponse.from(membershipPage.map(membership -> toResponse(membership,
                rolesByMembership.getOrDefault(membership.getId(), List.of()))));
    }

    @Transactional(readOnly = true)
    public MembershipResponse get(UUID actorUserId, UUID tenantId, UUID membershipId) {
        TenantMembership actor = tenantAccessService.requireActiveTenantMembership(actorUserId, tenantId);
        TenantMembership target = membershipRepository.findByTenantIdAndId(tenantId, membershipId)
                .orElseThrow(MembershipService::notFound);
        if (!target.getId().equals(actor.getId())) {
            rbacService.requirePermission(actorUserId, tenantId, "MEMBERSHIP_READ");
        }
        return toResponse(target, userRepository.findById(target.getUserId()).orElseThrow());
    }

    @Transactional
    public MembershipResponse updateStatus(UUID actorUserId, UUID tenantId, UUID membershipId,
                                           MembershipStatus requestedStatus) {
        tenantAccessService.lockTenantForMembershipMutation(tenantId);
        TenantMembership actor = rbacService.requirePermission(actorUserId, tenantId, "MEMBERSHIP_MANAGE");
        if (requestedStatus == MembershipStatus.INVITED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MEMBERSHIP_STATUS",
                    "Invitations can only be created through the invitation endpoint.");
        }
        TenantMembership target = membershipRepository.findByTenantIdAndId(tenantId, membershipId)
                .orElseThrow(MembershipService::notFound);
        MembershipStatus current = target.getStatus();
        if (current == MembershipStatus.REMOVED || current == requestedStatus
                || (current == MembershipStatus.INVITED && requestedStatus == MembershipStatus.ACTIVE)) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_MEMBERSHIP_STATUS",
                    "The requested membership status transition is not allowed.");
        }
        if (current == MembershipStatus.ACTIVE && requestedStatus != MembershipStatus.ACTIVE
                && membershipRoleRepository.countMembershipRole(tenantId, target.getId(), RbacService.TENANT_ADMIN) > 0
                && membershipRoleRepository.countActiveMembershipsWithRole(tenantId, RbacService.TENANT_ADMIN) <= 1) {
            throw new ApiException(HttpStatus.CONFLICT, "LAST_TENANT_ADMIN",
                    "The last active tenant administrator cannot be suspended or removed.");
        }
        target.setStatus(requestedStatus);
        TenantMembership updatedMembership = membershipRepository.save(target);
        auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(), "MEMBERSHIP_STATUS_CHANGED",
                "TENANT_MEMBERSHIP", membershipId,
                Map.of("previousStatus", current.name(), "newStatus", requestedStatus.name()));
        return toResponse(updatedMembership, userRepository.findById(target.getUserId()).orElseThrow());
    }

    @Transactional
    public void remove(UUID actorUserId, UUID tenantId, UUID membershipId) {
        updateStatus(actorUserId, tenantId, membershipId, MembershipStatus.REMOVED);
    }

    public MembershipResponse summary(TenantMembership membership) {
        return toResponse(membership, userRepository.findById(membership.getUserId()).orElseThrow());
    }

    @Transactional(readOnly = true)
    public List<CurrentUserResponse.MembershipSummary> currentUserMemberships(UUID userId) {
        return currentUserMembershipPage(userId, 0, 100).content();
    }

    @Transactional(readOnly = true)
    public PageResponse<CurrentUserResponse.MembershipSummary> currentUserMembershipPage(UUID userId, int page, int size) {
        validatePage(page, size);
        Page<CurrentUserMembershipProjection> memberships = membershipRepository.findCurrentUserMemberships(userId,
                PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "createdAt")));
        List<UUID> membershipIds = memberships.getContent().stream()
                .map(CurrentUserMembershipProjection::getMembershipId).toList();
        if (membershipIds.isEmpty()) {
            return new PageResponse<>(List.of(), memberships.getNumber(), memberships.getSize(),
                    memberships.getTotalElements(), memberships.getTotalPages());
        }
        List<UUID> activeMembershipIds = memberships.getContent().stream()
                .filter(membership -> membership.getStatus() == MembershipStatus.ACTIVE)
                .map(CurrentUserMembershipProjection::getMembershipId).toList();
        Map<UUID, List<String>> rolesByMembership = rbacService.roleCodesForUserMemberships(userId, membershipIds);
        Map<UUID, List<String>> permissionsByMembership = activeMembershipIds.isEmpty() ? Map.of()
                : rbacService.permissionCodesForUserMemberships(userId, activeMembershipIds);
        return PageResponse.from(memberships.map(membership -> new CurrentUserResponse.MembershipSummary(
                membership.getTenantId(), membership.getTenantName(), membership.getMembershipId(),
                membership.getStatus().name(), rolesByMembership.getOrDefault(membership.getMembershipId(), List.of()),
                permissionsByMembership.getOrDefault(membership.getMembershipId(), List.of()))));
    }

    private MembershipResponse toResponse(TenantMembership membership) {
        return toResponse(membership, userRepository.findById(membership.getUserId()).orElseThrow());
    }

    private MembershipResponse toResponse(TenantMembership membership, User user) {
        return new MembershipResponse(membership.getId(), membership.getTenantId(), membership.getUserId(),
                user.getEmail(), user.getDisplayName(), membership.getStatus(), membership.getJoinedAt(),
                rbacService.roleCodes(membership.getTenantId(), membership.getId()),
                membership.getCreatedAt(), membership.getUpdatedAt());
    }

    private static MembershipResponse toResponse(MembershipListProjection membership, List<String> roles) {
        return new MembershipResponse(membership.getId(), membership.getTenantId(), membership.getUserId(),
                membership.getEmail(), membership.getDisplayName(), membership.getStatus(), membership.getJoinedAt(),
                roles, membership.getCreatedAt(), membership.getUpdatedAt());
    }

    private static void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE", "Page must be non-negative and size must be between 1 and 100.");
        }
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested membership was not found.");
    }
}
