package com.flowforge.backend.rbac.service;

import com.flowforge.backend.audit.service.AuditEventService;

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
import java.util.Collection;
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
    private static final Map<String, String> BUILT_IN_ROLE_NAMES = Map.of(
            "TENANT_ADMIN", "Tenant Administrator",
            "WORKFLOW_ADMIN", "Workflow Administrator",
            "MANAGER", "Manager",
            "EMPLOYEE", "Employee",
            "AUDITOR", "Auditor");
    private static final Set<String> BUILT_IN_ROLES = BUILT_IN_ROLE_NAMES.keySet();

    private final TenantAccessService tenantAccessService;
    private final MembershipRepository membershipRepository;
    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final MembershipRoleRepository membershipRoleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final AuditEventService auditEventService;

    public RbacService(TenantAccessService tenantAccessService, MembershipRepository membershipRepository,
                       RoleRepository roleRepository, PermissionRepository permissionRepository,
                       MembershipRoleRepository membershipRoleRepository,
                       RolePermissionRepository rolePermissionRepository, AuditEventService auditEventService) {
        this.tenantAccessService = tenantAccessService;
        this.membershipRepository = membershipRepository;
        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
        this.membershipRoleRepository = membershipRoleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public void initializeTenantRoles(UUID tenantId) {
        Map<String, Role> roles = roleRepository.findByTenantIdAndCodeIn(tenantId, BUILT_IN_ROLES).stream()
                .collect(Collectors.toMap(Role::getCode, Function.identity()));
        List<Role> missingRoles = BUILT_IN_ROLE_NAMES.entrySet().stream()
                .filter(entry -> !roles.containsKey(entry.getKey()))
                .map(entry -> new Role(tenantId, entry.getKey(), entry.getValue())).toList();
        roleRepository.saveAllAndFlush(missingRoles).forEach(role -> roles.put(role.getCode(), role));

        Set<String> permissionCodes = BUILT_IN_ROLES.stream().flatMap(code -> builtInPermissions(code).stream())
                .collect(Collectors.toSet());
        Map<String, Permission> permissions = permissionRepository.findByCodeIn(permissionCodes).stream()
                .collect(Collectors.toMap(Permission::getCode, Function.identity()));
        List<UUID> roleIds = roles.values().stream().map(Role::getId).toList();
        Map<UUID, Set<String>> existingPermissionCodes = roleIds.isEmpty() ? Map.of()
                : rolePermissionRepository.findPermissionCodesByRoleIds(roleIds).stream()
                .collect(Collectors.groupingBy(RolePermissionRepository.RolePermissionCodeProjection::getRoleId,
                        Collectors.mapping(RolePermissionRepository.RolePermissionCodeProjection::getCode,
                                Collectors.toSet())));
        List<RolePermission> missingPermissions = roles.entrySet().stream()
                .flatMap(entry -> builtInPermissions(entry.getKey()).stream()
                        .filter(code -> permissions.containsKey(code)
                                && !existingPermissionCodes.getOrDefault(entry.getValue().getId(), Set.of())
                                .contains(code))
                        .map(code -> new RolePermission(entry.getValue().getId(), permissions.get(code).getId())))
                .toList();
        rolePermissionRepository.saveAll(missingPermissions);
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

    public TenantMembership requirePermission(UUID userId, UUID tenantId, String permissionCode) {
        TenantMembership membership = tenantAccessService.requireActiveTenantMembership(userId, tenantId);
        if (membershipRoleRepository.countMembershipPermission(tenantId, membership.getId(), permissionCode) == 0) {
            throw new AccessDeniedException("The required tenant permission is missing.");
        }
        return membership;
    }

    public TenantMembership requireTenantAdministrator(UUID userId, UUID tenantId) {
        TenantMembership membership = tenantAccessService.requireActiveMembership(userId, tenantId);
        if (membershipRoleRepository.countMembershipRole(tenantId, membership.getId(), TENANT_ADMIN) == 0) {
            throw new AccessDeniedException("Tenant administrator membership is required.");
        }
        return membership;
    }

    @Transactional(readOnly = true)
    public List<RoleResponse> listRoles(UUID userId, UUID tenantId) {
        requirePermission(userId, tenantId, "ROLE_READ");
        List<Role> roles = roleRepository.findByTenantIdOrderByCode(tenantId);
        Map<UUID, List<String>> permissionsByRole = rolePermissionRepository
                .findPermissionCodesByTenantId(tenantId).stream()
                .collect(Collectors.groupingBy(RolePermissionRepository.RolePermissionCodeProjection::getRoleId,
                        Collectors.mapping(RolePermissionRepository.RolePermissionCodeProjection::getCode,
                                Collectors.toList())));
        return roles.stream().map(role -> toRoleResponse(role,
                permissionsByRole.getOrDefault(role.getId(), List.of()))).toList();
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> listPermissions(UUID userId, UUID tenantId) {
        requirePermission(userId, tenantId, "ROLE_READ");
        return permissionRepository.findAllByOrderByCode().stream()
                .map(permission -> new PermissionResponse(permission.getCode(), permission.getDescription())).toList();
    }

    @Transactional
    public RoleResponse createRole(UUID userId, UUID tenantId, RoleCreateRequest request) {
        TenantMembership actor = requirePermission(userId, tenantId, "ROLE_MANAGE");
        if (BUILT_IN_ROLES.contains(request.code())) {
            throw conflict("BUILT_IN_ROLE", "Built-in roles cannot be created or replaced.");
        }
        if (roleRepository.existsByTenantIdAndCode(tenantId, request.code())) {
            throw conflict("ROLE_ALREADY_EXISTS", "A role with that code already exists.");
        }
        List<Permission> permissions = validateDelegablePermissions(actor, tenantId, request.permissions());
        Role role = roleRepository.saveAndFlush(new Role(tenantId, request.code(), request.name().trim()));
        permissions.forEach(permission -> rolePermissionRepository.save(new RolePermission(role.getId(), permission.getId())));
        auditEventService.recordUserEvent(tenantId, userId, actor.getId(), "ROLE_CREATED", "ROLE", role.getId(),
                Map.of("roleCode", role.getCode(), "permissionCodes",
                        permissions.stream().map(Permission::getCode).toList()));
        return toRoleResponse(role);
    }

    @Transactional
    public RoleResponse replaceRolePermissions(UUID userId, UUID tenantId, UUID roleId, Set<String> permissionCodes) {
        TenantMembership actor = requirePermission(userId, tenantId, "ROLE_MANAGE");
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId).orElseThrow(RbacService::roleNotFound);
        if (BUILT_IN_ROLES.contains(role.getCode())) {
            throw conflict("BUILT_IN_ROLE", "Built-in role permissions cannot be changed.");
        }
        List<Permission> permissions = validateDelegablePermissions(actor, tenantId, permissionCodes);
        rolePermissionRepository.deleteByRoleId(roleId);
        permissions.forEach(permission -> rolePermissionRepository.save(new RolePermission(roleId, permission.getId())));
        auditEventService.recordUserEvent(tenantId, userId, actor.getId(), "ROLE_PERMISSIONS_CHANGED", "ROLE", roleId,
                Map.of("roleCode", role.getCode(), "permissionCodes",
                        permissions.stream().map(Permission::getCode).toList()));
        return toRoleResponse(role);
    }

    @Transactional
    public void assignRole(UUID actorUserId, UUID tenantId, UUID targetMembershipId, UUID roleId) {
        tenantAccessService.lockTenantForMembershipMutation(tenantId);
        TenantMembership actor = requirePermission(actorUserId, tenantId, "ROLE_MANAGE");
        TenantMembership target = membershipRepository.findByTenantIdAndId(tenantId, targetMembershipId)
                .orElseThrow(RbacService::roleNotFound);
        if (target.getStatus() != MembershipStatus.ACTIVE) {
            throw conflict("MEMBERSHIP_INACTIVE", "Only an active membership can receive roles.");
        }
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId).orElseThrow(RbacService::roleNotFound);
        Set<String> assignedPermissions = new HashSet<>(rolePermissionRepository.findPermissionCodesByRoleId(roleId));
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
        auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(), "ROLE_ASSIGNED",
                "TENANT_MEMBERSHIP", targetMembershipId, Map.of("roleCode", role.getCode()));
    }

    @Transactional
    public void removeRole(UUID actorUserId, UUID tenantId, UUID targetMembershipId, UUID roleId) {
        tenantAccessService.lockTenantForMembershipMutation(tenantId);
        TenantMembership actor = requirePermission(actorUserId, tenantId, "ROLE_MANAGE");
        TenantMembership target = membershipRepository.findByTenantIdAndId(tenantId, targetMembershipId)
                .orElseThrow(RbacService::roleNotFound);
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId).orElseThrow(RbacService::roleNotFound);
        if (role.getCode().equals(TENANT_ADMIN)
                && target.getStatus() == MembershipStatus.ACTIVE
                && membershipRoleRepository.countActiveMembershipsWithRole(tenantId, TENANT_ADMIN) <= 1) {
            throw conflict("LAST_TENANT_ADMIN", "The last active tenant administrator cannot be removed.");
        }
        membershipRoleRepository.deleteByTenantIdAndMembershipIdAndRoleId(tenantId, targetMembershipId, roleId);
        auditEventService.recordUserEvent(tenantId, actorUserId, actor.getId(), "ROLE_REMOVED",
                "TENANT_MEMBERSHIP", targetMembershipId, Map.of("roleCode", role.getCode()));
    }

    @Transactional(readOnly = true)
    public List<String> roleCodes(UUID tenantId, UUID membershipId) {
        return membershipRoleRepository.findRoleCodes(tenantId, membershipId);
    }

    @Transactional(readOnly = true)
    public List<String> permissionCodes(UUID tenantId, UUID membershipId) {
        return membershipRoleRepository.findPermissionCodes(tenantId, membershipId);
    }

    @Transactional(readOnly = true)
    public Map<UUID, List<String>> roleCodesForTenantMemberships(UUID tenantId, Collection<UUID> membershipIds) {
        if (membershipIds.isEmpty()) {
            return Map.of();
        }
        return membershipCodesById(membershipRoleRepository
                .findRoleCodesForTenantMemberships(tenantId, membershipIds));
    }

    @Transactional(readOnly = true)
    public Map<UUID, List<String>> roleCodesForUserMemberships(UUID userId, Collection<UUID> membershipIds) {
        if (membershipIds.isEmpty()) {
            return Map.of();
        }
        return membershipCodesById(membershipRoleRepository
                .findRoleCodesForUserMemberships(userId, membershipIds));
    }

    @Transactional(readOnly = true)
    public Map<UUID, List<String>> permissionCodesForUserMemberships(UUID userId,
                                                                      Collection<UUID> membershipIds) {
        if (membershipIds.isEmpty()) {
            return Map.of();
        }
        return membershipCodesById(membershipRoleRepository
                .findPermissionCodesForUserMemberships(userId, membershipIds));
    }


    private void assignBuiltInRole(UUID tenantId, UUID membershipId, String code, UUID assignedByMembershipId) {
        Role role = roleRepository.findByTenantIdAndCode(tenantId, code)
                .orElseThrow(() -> new IllegalStateException("Tenant role catalog has not been initialized."));
        if (!membershipRoleRepository.existsByTenantIdAndMembershipIdAndRoleId(tenantId, membershipId, role.getId())) {
            membershipRoleRepository.save(new MembershipRole(tenantId, membershipId, role.getId(), assignedByMembershipId));
            TenantMembership actor = membershipRepository.findByTenantIdAndId(tenantId, assignedByMembershipId)
                    .orElseThrow(RbacService::roleNotFound);
            auditEventService.recordUserEvent(tenantId, actor.getUserId(), actor.getId(), "ROLE_ASSIGNED",
                    "TENANT_MEMBERSHIP", membershipId, Map.of("roleCode", role.getCode()));
        }
    }

    private List<Permission> validateDelegablePermissions(TenantMembership actor, UUID tenantId,
                                                          Set<String> permissionCodes) {
        Set<String> codes = permissionCodes == null ? Set.of() : permissionCodes;
        List<Permission> permissions = permissionRepository.findByCodeIn(codes);
        Set<String> found = permissions.stream().map(Permission::getCode).collect(Collectors.toSet());
        if (!found.equals(codes)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_PERMISSION", "One or more permissions are unknown.");
        }
        if (codes.isEmpty()) {
            return permissions;
        }
        Set<String> actorPermissions = new HashSet<>(
                membershipRoleRepository.findPermissionCodes(tenantId, actor.getId()));
        if (!actorPermissions.containsAll(codes)) {
            throw new AccessDeniedException("You cannot grant permissions you do not hold.");
        }
        return permissions;
    }

    private RoleResponse toRoleResponse(Role role) {
        return toRoleResponse(role, rolePermissionRepository.findPermissionCodesByRoleId(role.getId()));
    }

    private static RoleResponse toRoleResponse(Role role, List<String> permissions) {
        return new RoleResponse(role.getId(), role.getTenantId(), role.getCode(), role.getName(), permissions,
                role.getCreatedAt());
    }

    private static Map<UUID, List<String>> membershipCodesById(
            List<MembershipRoleRepository.MembershipCodeProjection> codeProjections) {
        return codeProjections.stream().collect(Collectors.groupingBy(
                MembershipRoleRepository.MembershipCodeProjection::getMembershipId,
                Collectors.mapping(MembershipRoleRepository.MembershipCodeProjection::getCode,
                        Collectors.toList())));
    }

    private static Set<String> builtInPermissions(String roleCode) {
        return switch (roleCode) {
            case "TENANT_ADMIN" -> Set.of("TENANT_READ", "TENANT_UPDATE", "MEMBERSHIP_READ", "MEMBERSHIP_MANAGE",
                    "AUDIT_READ",
                    "ROLE_READ", "ROLE_MANAGE", "EMPLOYEE_READ", "EMPLOYEE_CREATE", "EMPLOYEE_UPDATE",
                    "EMPLOYEE_STATUS_MANAGE", "WORKFLOW_READ", "WORKFLOW_CREATE", "WORKFLOW_UPDATE",
                    "WORKFLOW_PUBLISH", "WORKFLOW_EXECUTE", "WORKFLOW_RUN_READ", "WORKFLOW_RUN_CANCEL",
                    "WORKFLOW_RUN_PAYLOAD_READ", "APPROVAL_TASK_READ", "APPROVAL_DECIDE");
            case "WORKFLOW_ADMIN" -> Set.of("TENANT_READ", "WORKFLOW_READ", "WORKFLOW_CREATE", "WORKFLOW_UPDATE",
                    "WORKFLOW_PUBLISH", "WORKFLOW_EXECUTE", "WORKFLOW_RUN_READ", "WORKFLOW_RUN_CANCEL");
            case "MANAGER" -> Set.of("TENANT_READ", "EMPLOYEE_READ", "EMPLOYEE_UPDATE", "WORKFLOW_RUN_READ",
                    "APPROVAL_TASK_READ", "APPROVAL_DECIDE");
            case "EMPLOYEE" -> Set.of("TENANT_READ");
            case "AUDITOR" -> Set.of("TENANT_READ", "MEMBERSHIP_READ", "ROLE_READ", "AUDIT_READ", "EMPLOYEE_READ",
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
