package com.flowforge.backend.common.tenant;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.membership.entity.MembershipStatus;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.tenant.entity.Tenant;
import com.flowforge.backend.tenant.entity.TenantStatus;
import com.flowforge.backend.tenant.repository.TenantRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class TenantAccessService {

    private final TenantRepository tenantRepository;
    private final MembershipRepository membershipRepository;

    public TenantAccessService(TenantRepository tenantRepository, MembershipRepository membershipRepository) {
        this.tenantRepository = tenantRepository;
        this.membershipRepository = membershipRepository;
    }

    @Transactional(readOnly = true)
    public Tenant requireTenant(UUID tenantId) {
        return tenantRepository.findById(tenantId)
                .orElseThrow(() -> notFound());
    }

    @Transactional
    public void lockTenantForMembershipMutation(UUID tenantId) {
        tenantRepository.findByIdForUpdate(tenantId).orElseThrow(TenantAccessService::notFound);
    }

    @Transactional(readOnly = true)
    public TenantMembership requireActiveMembership(UUID userId, UUID tenantId) {
        TenantMembership membership = membershipRepository.findByTenantIdAndUserId(tenantId, userId)
                .orElseThrow(TenantAccessService::notFound);
        if (membership.getStatus() != MembershipStatus.ACTIVE) {
            throw notFound();
        }
        return membership;
    }

    @Transactional(readOnly = true)
    public TenantMembership requireActiveTenantMembership(UUID userId, UUID tenantId) {
        Tenant tenant = requireTenant(tenantId);
        TenantMembership membership = requireActiveMembership(userId, tenantId);
        if (tenant.getStatus() != TenantStatus.ACTIVE) {
            throw new ApiException(HttpStatus.CONFLICT, "TENANT_INACTIVE", "The tenant is not active.");
        }
        return membership;
    }

    @Transactional(readOnly = true)
    public boolean hasActiveTenantMembership(UUID userId, UUID tenantId) {
        return tenantRepository.findById(tenantId)
                .filter(tenant -> tenant.getStatus() == TenantStatus.ACTIVE)
                .flatMap(tenant -> membershipRepository.findByTenantIdAndUserId(tenantId, userId))
                .filter(membership -> membership.getStatus() == MembershipStatus.ACTIVE)
                .isPresent();
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested resource was not found.");
    }
}
