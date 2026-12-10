package com.flowforge.backend.identity.service;

import com.flowforge.backend.audit.service.AuditEventService;
import com.flowforge.backend.identity.repository.UserRepository;
import com.flowforge.backend.membership.entity.MembershipStatus;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.membership.repository.MembershipRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthenticationAuditService {

    private final AuditEventService auditEventService;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;

    public AuthenticationAuditService(AuditEventService auditEventService, UserRepository userRepository,
                                      MembershipRepository membershipRepository) {
        this.auditEventService = auditEventService;
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
    }

    @Transactional
    public void recordLoginSucceeded(UUID userId) {
        recordForActiveMemberships(userId, "AUTHENTICATION_SUCCEEDED", "SUCCEEDED");
    }

    @Transactional
    public void recordLoginFailure(String email) {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        userRepository.findByEmail(normalizedEmail).ifPresent(user -> membershipRepository
                .findByUserIdOrderByCreatedAt(user.getId()).stream()
                .filter(membership -> membership.getStatus() == MembershipStatus.ACTIVE)
                .forEach(membership -> auditEventService.recordSystemEvent(membership.getTenantId(),
                        "AUTHENTICATION_FAILED", "USER", user.getId(), Map.of("outcome", "FAILED"))));
    }

    @Transactional
    public void recordLogout(UUID userId) {
        recordForActiveMemberships(userId, "AUTHENTICATION_LOGGED_OUT", "SUCCEEDED");
    }

    private void recordForActiveMemberships(UUID userId, String eventType, String outcome) {
        List<TenantMembership> memberships = membershipRepository.findByUserIdOrderByCreatedAt(userId);
        for (TenantMembership membership : memberships) {
            if (membership.getStatus() == MembershipStatus.ACTIVE) {
                auditEventService.recordUserEvent(membership.getTenantId(), userId, membership.getId(), eventType,
                        "USER", userId, Map.of("outcome", outcome));
            }
        }
    }
}