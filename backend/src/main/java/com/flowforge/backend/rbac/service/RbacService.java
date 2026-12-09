package com.flowforge.backend.rbac.service;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.membership.entity.MembershipStatus;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.rbac.dto.PermissionResponse;
import com.flowforge.backend.rbac.dto.RoleCreateRequest;
import com.flowforge.backend.rbac.dto.RoleResponse;
import com.flowforge.backend.rbac.entity.MembershipRole;
import com.flowforge.backend.rbac.entity.Permission;
import com.flowforge.backend.rbac.entity.Role;
import com.flowforge.backend.rbac.entity.RolePermission;
import com.flowforge.backend.rbac.repository.MembershipRoleRepository;
import com.flowforge.backend.rbac.repository.PermissionRepository;
import com.flowforge.backend.rbac.repository.RolePermissionRepository;
import com.flowforge.backend.rbac.repository.RoleRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class RbacService {

    public static final String TENANT_ADMIN = "TENANT_ADMIN";
    public static final String EMPLOYEE = "EMPLOYEE";
    private static final Set<String> BUILT_IN_ROLES = Set.of(
            "TENANT_ADMIN", "WORKFLOW_ADMIN", "MANAGER", "EMPLOYEE", "AUDITOR"
    );

    private final TenantAccessService tenantAccessService;
    private final MembershipRepository membershipRepository;
    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final MembershipRoleRepository membershipRoleRepository;
    private final RolePermissionRepository rolePermissionRepository;

    public RbacService(TenantAccessService tenantAccessService, MembershipRepository membershipRepository,
                       RoleRepository roleRepository, PermissionRepository permissionRepository,
                       MembershipRoleRepository membershipRoleRepository,
                       RolePermissionRepository rolePermissionRepository) {
        this.tenantAccessService = tenantAccessService;
        this.membershipRepository = membershipRepository;
        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
        this.membershipRoleRepository = membershipRoleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
    }

    @Transactional
    public void initializeTenantRoles(UUID tenantId) {
        createBuiltInRole(tenantId, "TENANT_ADMIN", "Tenant Administrator");
        createBuiltInRole(tenantId, "WORKFLOW_ADMIN", "Workflow Administrator");
        createBuiltInRole(tenantId, "MANAGER", "Manager");
        createBuiltInRole(tenantId, "EMPLOYEE", "Employee");
        createBuiltInRole(tenantId, "AUDITOR", "Auditor");
    }

    @Transactional
    public void assignInitialTenantAdmin(UUID tenantId, UUID membershipId) {
        assignBuiltInRole(tenantId, membershipId, TENANT_ADMIN, membershipId);
    }

    @Transactional
    public void assignDefaultEmployeeRole(UUID tenantId, UUID membershipId, UUID assigningMembershipId) {
        assignBuiltInRole(tenantId, membershipId, EMPLOYEE, assigningMembershipId);
    }

    @Transactional(readOnly = true)
    public boolean hasPermission(UUID userId, UUID tenantId, String permissionCode) {
        if (!tenantAccessService.hasActiveTenantMembership(userId, tenantId)) {
            return false;
        }
        TenantMembership membership = membershipRepository.findByTenantIdAndUserId(tenantId, userId).orElseThrow();
        return membershipRoleRepository.countMembershipPermission(tenantId, membership.getId(), permissionCode) > 0;
    }

    @Transactional(readOnly = true)
    public boolean hasRole(UUID userId, UUID tenantId, String roleCode) {
        if (membershipRepository.findByTenantIdAndUserId(tenantId, userId)
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE).isEmpty()) {
            return false;
        }
        TenantMembership membership = membershipRepository.findByTenantIdAndUserId(tenantId, userId).orElseThrow();
        return membershipRoleRepository.countMembershipRole(tenantId, membership.getId(), roleCode) > 0;
    }

    public void requirePermission(UUID userId, UUID tenantId, String permissionCode) {
        tenantAccessService.requireActiveTenantMembership(userId, tenantId);
        if (!hasPermission(userId, tenantId, permissionCode)) {
            throw new AccessDeniedException("The required tenant permission is missing.");
        }
    }

    public void requireTenantAdministrator(UUID userId, UUID tenantId) {
        tenantAccessService.requireActiveMembership(userId, tenantId);
        if (!hasRole(userId, tenantId, TENANT_ADMIN)) {
            throw new AccessDeniedException("Tenant administrator membership is required.");
        }
    }

    @Transactional(readOnly = true)
    public List<RoleResponse> listRoles(UUID userId, UUID tenantId) {
        requirePermission(userId, tenantId, "ROLE_READ");
        return roleRepository.findByTenantIdOrderByCode(tenantId).stream().map(this::toRoleResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> listPermissions(UUID userId, UUID tenantId) {
        requirePermission(userId, tenantId, "ROLE_READ");
        return permissionRepository.findAllByOrderByCode().stream()
                .map(permission -> new PermissionResponse(permission.getCode(), permission.getDescription())).toList();
    }

    @Transactional
    public RoleResponse createRole(UUID userId, UUID tenantId, RoleCreateRequest request) {
        TenantMembership actor = tenantAccessService.requireActiveTenantMembership(userId, tenantId);
        requirePermission(userId, tenantId, "ROLE_MANAGE");
        if (BUILT_IN_ROLES.contains(request.code())) {
            throw conflict("BUILT_IN_ROLE", "Built-in roles cannot be created or replaced.");
        }
        if (roleRepository.existsByTenantIdAndCode(tenantId, request.code())) {
            throw conflict("ROLE_ALREADY_EXISTS", "A role with that code already exists.");
        }
        List<Permission> permissions = validateDelegablePermissions(userId, tenantId, request.permissions());
        Role role = roleRepository.saveAndFlush(new Role(tenantId, request.code(), request.name().trim()));
        permissions.forEach(permission -> rolePermissionRepository.save(new RolePermission(role.getId(), permission.getId())));
        return toRoleResponse(role);
    }

    @Transactional
    public RoleResponse replaceRolePermissions(UUID userId, UUID tenantId, UUID roleId, Set<String> permissionCodes) {
        requirePermission(userId, tenantId, "ROLE_MANAGE");
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId).orElseThrow(RbacService::roleNotFound);
        if (BUILT_IN_ROLES.contains(role.getCode())) {
            throw conflict("BUILT_IN_ROLE", "Built-in role permissions cannot be changed.");
        }
        List<Permission> permissions = validateDelegablePermissions(userId, tenantId, permissionCodes);
        rolePermissionRepository.deleteByRoleId(roleId);
        permissions.forEach(permission -> rolePermissionRepository.save(new RolePermission(roleId, permission.getId())));
        return toRoleResponse(role);
    }

    @Transactional
    public void assignRole(UUID actorUserId, UUID tenantId, UUID targetMembershipId, UUID roleId) {
        TenantMembership actor = tenantAccessService.requireActiveTenantMembership(actorUserId, tenantId);
        requirePermission(actorUserId, tenantId, "ROLE_MANAGE");
        TenantMembership target = membershipRepository.findByTenantIdAndId(tenantId, targetMembershipId)
                .orElseThrow(RbacService::roleNotFound);
        if (target.getStatus() != MembershipStatus.ACTIVE) {
            throw conflict("MEMBERSHIP_INACTIVE", "Only an active membership can receive roles.");
        }
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId).orElseThrow(RbacService::roleNotFound);
        Set<String> assignedPermissions = rolePermissionRepository.findByRoleId(roleId).stream()
                .map(RolePermission::getPermissionId).map(permissionRepository::findById)
                .flatMap(java.util.Optional::stream).map(Permission::getCode).collect(Collectors.toSet());
        Set<String> actorPermissions = new HashSet<>(membershipRoleRepository.findPermissionCodes(tenantId, actor.getId()));
        if (!actorPermissions.containsAll(assignedPermissions)) {
            throw new AccessDeniedException("You cannot grant permissions you do not hold.");
        }
        if (role.getCode().equals(TENANT_ADMIN) && !hasRole(actorUserId, tenantId, TENANT_ADMIN)) {
            throw new AccessDeniedException("Only a tenant administrator may assign the administrator role.");
        }
        if (membershipRoleRepository.existsByTenantIdAndMembershipIdAndRoleId(tenantId, targetMembershipId, roleId)) {
            throw conflict("ROLE_ALREADY_ASSIGNED", "The membership already has this role.");
        }
        membershipRoleRepository.save(new MembershipRole(tenantId, targetMembershipId, roleId, actor.getId()));
    }

    @Transactional
    public void removeRole(UUID actorUserId, UUID tenantId, UUID targetMembershipId, UUID roleId) {
        TenantMembership actor = tenantAccessService.requireActiveTenantMembership(actorUserId, tenantId);
        requirePermission(actorUserId, tenantId, "ROLE_MANAGE");
        TenantMembership target = membershipRepository.findByTenantIdAndId(tenantId, targetMembershipId)
                .orElseThrow(RbacService::roleNotFound);
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId).orElseThrow(RbacService::roleNotFound);
        if (role.getCode().equals(TENANT_ADMIN)
                && target.getStatus() == MembershipStatus.ACTIVE
                && membershipRoleRepository.countActiveMembershipsWithRole(tenantId, TENANT_ADMIN) <= 1) {
            throw conflict("LAST_TENANT_ADMIN", "The last active tenant administrator cannot be removed.");
        }
        membershipRoleRepository.deleteByTenantIdAndMembershipIdAndRoleId(tenantId, targetMembershipId, roleId);
    }

    @Transactional(readOnly = true)
    public List<String> roleCodes(UUID tenantId, UUID membershipId) {
        return membershipRoleRepository.findRoleCodes(tenantId, membershipId);
    }

    @Transactional(readOnly = true)
    public List<String> permissionCodes(UUID tenantId, UUID membershipId) {
        return membershipRoleRepository.findPermissionCodes(tenantId, membershipId);
    }

    private void createBuiltInRole(UUID tenantId, String code, String name) {
        Role role = roleRepository.findByTenantIdAndCode(tenantId, code)
                .orElseGet(() -> roleRepository.saveAndFlush(new Role(tenantId, code, name)));
        Map<String, Permission> permissions = permissionRepository.findAll().stream()
                .collect(Collectors.toMap(Permission::getCode, Function.identity()));
        Set<String> codes = builtInPermissions(code);
        for (String permissionCode : codes) {
            Permission permission = permissions.get(permissionCode);
            if (permission != null && !rolePermissionRepository.existsByRoleIdAndPermissionId(role.getId(), permission.getId())) {
                rolePermissionRepository.save(new RolePermission(role.getId(), permission.getId()));
            }
        }
    }

    private void assignBuiltInRole(UUID tenantId, UUID membershipId, String code, UUID assignedByMembershipId) {
        Role role = roleRepository.findByTenantIdAndCode(tenantId, code)
                .orElseThrow(() -> new IllegalStateException("Tenant role catalog has not been initialized."));
        if (!membershipRoleRepository.existsByTenantIdAndMembershipIdAndRoleId(tenantId, membershipId, role.getId())) {
            membershipRoleRepository.save(new MembershipRole(tenantId, membershipId, role.getId(), assignedByMembershipId));
        }
    }

    private List<Permission> validateDelegablePermissions(UUID userId, UUID tenantId, Set<String> permissionCodes) {
        Set<String> codes = permissionCodes == null ? Set.of() : permissionCodes;
        List<Permission> permissions = permissionRepository.findByCodeIn(codes);
        Set<String> found = permissions.stream().map(Permission::getCode).collect(Collectors.toSet());
        if (!found.equals(codes)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_PERMISSION", "One or more permissions are unknown.");
        }
        for (String permission : codes) {
            if (!hasPermission(userId, tenantId, permission)) {
                throw new AccessDeniedException("You cannot grant permissions you do not hold.");
            }
        }
        return permissions;
    }

    private RoleResponse toRoleResponse(Role role) {
        List<String> permissions = rolePermissionRepository.findByRoleId(role.getId()).stream()
                .map(RolePermission::getPermissionId).map(permissionRepository::findById)
                .flatMap(java.util.Optional::stream).map(Permission::getCode).sorted().toList();
        return new RoleResponse(role.getId(), role.getTenantId(), role.getCode(), role.getName(), permissions,
                role.getCreatedAt());
    }

    private static Set<String> builtInPermissions(String roleCode) {
        return switch (roleCode) {
            case "TENANT_ADMIN" -> Set.of("TENANT_READ", "TENANT_UPDATE", "MEMBERSHIP_READ", "MEMBERSHIP_MANAGE",
                    "ROLE_READ", "ROLE_MANAGE", "EMPLOYEE_READ", "EMPLOYEE_CREATE", "EMPLOYEE_UPDATE",
                    "EMPLOYEE_STATUS_MANAGE", "WORKFLOW_READ", "WORKFLOW_CREATE", "WORKFLOW_UPDATE",
                    "WORKFLOW_PUBLISH", "WORKFLOW_EXECUTE", "WORKFLOW_RUN_READ", "WORKFLOW_RUN_CANCEL",
                    "WORKFLOW_RUN_PAYLOAD_READ", "APPROVAL_TASK_READ", "APPROVAL_DECIDE");
            case "WORKFLOW_ADMIN" -> Set.of("TENANT_READ", "WORKFLOW_READ", "WORKFLOW_CREATE", "WORKFLOW_UPDATE",
                    "WORKFLOW_PUBLISH", "WORKFLOW_EXECUTE", "WORKFLOW_RUN_READ", "WORKFLOW_RUN_CANCEL");
            case "MANAGER" -> Set.of("TENANT_READ", "EMPLOYEE_READ", "EMPLOYEE_UPDATE", "WORKFLOW_RUN_READ",
                    "APPROVAL_TASK_READ", "APPROVAL_DECIDE");
            case "EMPLOYEE" -> Set.of("TENANT_READ");
            case "AUDITOR" -> Set.of("TENANT_READ", "MEMBERSHIP_READ", "ROLE_READ", "EMPLOYEE_READ",
                    "WORKFLOW_READ", "WORKFLOW_RUN_READ", "APPROVAL_TASK_READ");
            default -> Set.of();
        };
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    private static ApiException roleNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested role or membership was not found.");
    }
}
