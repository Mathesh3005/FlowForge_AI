package com.flowforge.backend.common.security;

import com.flowforge.backend.identity.service.IdentityPrincipal;
import com.flowforge.backend.rbac.service.RbacService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component("tenantAuthorization")
public class TenantAuthorization {

    private final RbacService rbacService;

    public TenantAuthorization(RbacService rbacService) {
        this.rbacService = rbacService;
    }

    public boolean hasPermission(UUID tenantId, Authentication authentication, String permissionCode) {
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof IdentityPrincipal principal)) {
            return false;
        }
        return rbacService.hasPermission(principal.getUserId(), tenantId, permissionCode);
    }
}
