package com.flowforge.backend.rbac.controller;

import com.flowforge.backend.identity.service.IdentityPrincipal;
import com.flowforge.backend.rbac.dto.PermissionResponse;
import com.flowforge.backend.rbac.dto.RoleAssignmentRequest;
import com.flowforge.backend.rbac.dto.RoleCreateRequest;
import com.flowforge.backend.rbac.dto.RolePermissionRequest;
import com.flowforge.backend.rbac.dto.RoleResponse;
import com.flowforge.backend.rbac.service.RbacService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}")
public class RbacController {

    private final RbacService rbacService;

    public RbacController(RbacService rbacService) {
        this.rbacService = rbacService;
    }

    @GetMapping("/roles")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'ROLE_READ')")
    public List<RoleResponse> roles(@PathVariable UUID tenantId,
                                    @AuthenticationPrincipal IdentityPrincipal principal) {
        return rbacService.listRoles(principal.getUserId(), tenantId);
    }

    @GetMapping("/permissions")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'ROLE_READ')")
    public List<PermissionResponse> permissions(@PathVariable UUID tenantId,
                                                @AuthenticationPrincipal IdentityPrincipal principal) {
        return rbacService.listPermissions(principal.getUserId(), tenantId);
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'ROLE_MANAGE')")
    public RoleResponse createRole(@PathVariable UUID tenantId, @Valid @RequestBody RoleCreateRequest request,
                                   @AuthenticationPrincipal IdentityPrincipal principal) {
        return rbacService.createRole(principal.getUserId(), tenantId, request);
    }

    @PutMapping("/roles/{roleId}/permissions")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'ROLE_MANAGE')")
    public RoleResponse replacePermissions(@PathVariable UUID tenantId, @PathVariable UUID roleId,
                                           @Valid @RequestBody RolePermissionRequest request,
                                           @AuthenticationPrincipal IdentityPrincipal principal) {
        return rbacService.replaceRolePermissions(principal.getUserId(), tenantId, roleId, request.permissions());
    }

    @PostMapping("/memberships/{membershipId}/roles")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'ROLE_MANAGE')")
    public void assignRole(@PathVariable UUID tenantId, @PathVariable UUID membershipId,
                           @Valid @RequestBody RoleAssignmentRequest request,
                           @AuthenticationPrincipal IdentityPrincipal principal) {
        rbacService.assignRole(principal.getUserId(), tenantId, membershipId, request.roleId());
    }

    @DeleteMapping("/memberships/{membershipId}/roles/{roleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'ROLE_MANAGE')")
    public void removeRole(@PathVariable UUID tenantId, @PathVariable UUID membershipId,
                           @PathVariable UUID roleId, @AuthenticationPrincipal IdentityPrincipal principal) {
        rbacService.removeRole(principal.getUserId(), tenantId, membershipId, roleId);
    }
}
