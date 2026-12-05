package com.flowforge.backend.tenant.service;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.membership.entity.MembershipStatus;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.rbac.service.RbacService;
import com.flowforge.backend.tenant.dto.TenantCreateRequest;
import com.flowforge.backend.tenant.dto.TenantResponse;
import com.flowforge.backend.tenant.dto.TenantUpdateRequest;
import com.flowforge.backend.tenant.entity.Tenant;
import com.flowforge.backend.tenant.entity.TenantStatus;
import com.flowforge.backend.tenant.repository.TenantRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class TenantService {

    private final TenantRepository tenantRepository;
    private final MembershipRepository membershipRepository;
    private final TenantAccessService tenantAccessService;
    private final RbacService rbacService;

    public TenantService(TenantRepository tenantRepository, MembershipRepository membershipRepository,
                         TenantAccessService tenantAccessService, RbacService rbacService) {
        this.tenantRepository = tenantRepository;
        this.membershipRepository = membershipRepository;
        this.tenantAccessService = tenantAccessService;
        this.rbacService = rbacService;
    }

    @Transactional
    public TenantResponse create(UUID ownerUserId, TenantCreateRequest request) {
        String name = request.name().trim();
        String slug = request.slug().trim().toLowerCase(java.util.Locale.ROOT);
        if (tenantRepository.existsBySlug(slug)) {
            throw conflict("TENANT_SLUG_IN_USE", "A tenant already uses that slug.");
        }
        try {
            Tenant tenant = tenantRepository.saveAndFlush(new Tenant(name, slug));
            rbacService.initializeTenantRoles(tenant.getId());
            TenantMembership owner = membershipRepository.saveAndFlush(
                    new TenantMembership(tenant.getId(), ownerUserId, MembershipStatus.ACTIVE));
            owner.accept();
            rbacService.assignInitialTenantAdmin(tenant.getId(), owner.getId());
            return toResponse(tenant);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "TENANT_CREATE_CONFLICT",
                    "Unable to create the tenant with these details.", exception);
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<TenantResponse> listAccessible(UUID userId, int page, int size) {
        validatePage(page, size);
        return PageResponse.from(tenantRepository.findAccessibleToUser(userId,
                PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "name"))).map(TenantService::toResponse));
    }

    @Transactional(readOnly = true)
    public TenantResponse get(UUID userId, UUID tenantId) {
        Tenant tenant = tenantAccessService.requireTenant(tenantId);
        tenantAccessService.requireActiveMembership(userId, tenantId);
        if (tenant.getStatus() != TenantStatus.ACTIVE
                && !rbacService.hasRole(userId, tenantId, RbacService.TENANT_ADMIN)) {
            throw new ApiException(HttpStatus.CONFLICT, "TENANT_INACTIVE", "The tenant is not active.");
        }
        return toResponse(tenant);
    }

    @Transactional
    public TenantResponse update(UUID userId, UUID tenantId, TenantUpdateRequest request) {
        rbacService.requirePermission(userId, tenantId, "TENANT_UPDATE");
        Tenant tenant = tenantAccessService.requireTenant(tenantId);
        String slug = request.slug().trim().toLowerCase(java.util.Locale.ROOT);
        if (!tenant.getSlug().equals(slug) && tenantRepository.existsBySlug(slug)) {
            throw conflict("TENANT_SLUG_IN_USE", "A tenant already uses that slug.");
        }
        tenant.update(request.name().trim(), slug);
        try {
            return toResponse(tenantRepository.saveAndFlush(tenant));
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "TENANT_UPDATE_CONFLICT",
                    "Unable to update the tenant with these details.", exception);
        }
    }

    @Transactional
    public TenantResponse suspend(UUID userId, UUID tenantId) {
        rbacService.requirePermission(userId, tenantId, "TENANT_UPDATE");
        Tenant tenant = tenantAccessService.requireTenant(tenantId);
        if (tenant.getStatus() != TenantStatus.ACTIVE) {
            throw conflict("INVALID_TENANT_STATUS", "Only an active tenant can be suspended.");
        }
        tenant.setStatus(TenantStatus.SUSPENDED);
        return toResponse(tenantRepository.save(tenant));
    }

    @Transactional
    public TenantResponse activate(UUID userId, UUID tenantId) {
        rbacService.requireTenantAdministrator(userId, tenantId);
        Tenant tenant = tenantAccessService.requireTenant(tenantId);
        if (tenant.getStatus() != TenantStatus.SUSPENDED) {
            throw conflict("INVALID_TENANT_STATUS", "Only a suspended tenant can be activated.");
        }
        tenant.setStatus(TenantStatus.ACTIVE);
        return toResponse(tenantRepository.save(tenant));
    }

    private static TenantResponse toResponse(Tenant tenant) {
        return new TenantResponse(tenant.getId(), tenant.getName(), tenant.getSlug(), tenant.getStatus(),
                tenant.getCreatedAt(), tenant.getUpdatedAt());
    }

    private static void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE", "Page must be non-negative and size must be between 1 and 100.");
        }
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }
}
