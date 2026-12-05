package com.flowforge.backend.employee.service;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.employee.dto.EmployeeCreateRequest;
import com.flowforge.backend.employee.dto.EmployeeResponse;
import com.flowforge.backend.employee.dto.EmployeeUpdateRequest;
import com.flowforge.backend.employee.entity.Employee;
import com.flowforge.backend.employee.entity.EmploymentStatus;
import com.flowforge.backend.employee.repository.EmployeeRepository;
import com.flowforge.backend.membership.entity.MembershipStatus;
import com.flowforge.backend.membership.entity.TenantMembership;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.rbac.service.RbacService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class EmployeeService {

    private static final Set<String> SORT_FIELDS = Set.of(
            "employeeNumber", "department", "jobTitle", "employmentStatus", "startDate", "createdAt"
    );

    private final EmployeeRepository employeeRepository;
    private final MembershipRepository membershipRepository;
    private final TenantAccessService tenantAccessService;
    private final RbacService rbacService;

    public EmployeeService(EmployeeRepository employeeRepository, MembershipRepository membershipRepository,
                           TenantAccessService tenantAccessService, RbacService rbacService) {
        this.employeeRepository = employeeRepository;
        this.membershipRepository = membershipRepository;
        this.tenantAccessService = tenantAccessService;
        this.rbacService = rbacService;
    }

    @Transactional
    public EmployeeResponse create(UUID actorUserId, UUID tenantId, EmployeeCreateRequest request) {
        rbacService.requirePermission(actorUserId, tenantId, "EMPLOYEE_CREATE");
        TenantMembership employeeMembership = requireActiveMembership(tenantId, request.membershipId());
        UUID managerId = validateManager(tenantId, null, request.managerEmployeeId());
        String number = normalizeEmployeeNumber(request.employeeNumber());
        if (employeeRepository.existsByTenantIdAndEmployeeNumber(tenantId, number)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMPLOYEE_NUMBER_IN_USE",
                    "An employee already uses that number in this tenant.");
        }
        try {
            Employee employee = employeeRepository.saveAndFlush(new Employee(tenantId, employeeMembership.getId(),
                    number, normalizeOptional(request.department()), normalizeOptional(request.jobTitle()),
                    managerId, request.startDate()));
            return toResponse(employee);
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "EMPLOYEE_CREATE_CONFLICT",
                    "Unable to create the employee profile with these details.", exception);
        }
    }

    @Transactional
    public EmployeeResponse update(UUID actorUserId, UUID tenantId, UUID employeeId, EmployeeUpdateRequest request) {
        rbacService.requirePermission(actorUserId, tenantId, "EMPLOYEE_UPDATE");
        Employee employee = findEmployee(tenantId, employeeId);
        UUID managerId = validateManager(tenantId, employeeId, request.managerEmployeeId());
        String number = normalizeEmployeeNumber(request.employeeNumber());
        if (!employee.getEmployeeNumber().equals(number)
                && employeeRepository.existsByTenantIdAndEmployeeNumber(tenantId, number)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMPLOYEE_NUMBER_IN_USE",
                    "An employee already uses that number in this tenant.");
        }
        employee.update(number, normalizeOptional(request.department()), normalizeOptional(request.jobTitle()),
                managerId, request.startDate());
        try {
            return toResponse(employeeRepository.saveAndFlush(employee));
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "EMPLOYEE_UPDATE_CONFLICT",
                    "Unable to update the employee profile with these details.", exception);
        }
    }

    @Transactional(readOnly = true)
    public EmployeeResponse get(UUID actorUserId, UUID tenantId, UUID employeeId) {
        tenantAccessService.requireActiveTenantMembership(actorUserId, tenantId);
        Employee employee = findEmployee(tenantId, employeeId);
        if (!rbacService.hasPermission(actorUserId, tenantId, "EMPLOYEE_READ")) {
            boolean isOwnProfile = membershipRepository.findByTenantIdAndId(tenantId, employee.getMembershipId())
                    .map(membership -> membership.getUserId().equals(actorUserId)).orElse(false);
            if (!isOwnProfile) {
                throw new AccessDeniedException("Employee read permission is required.");
            }
        }
        return toResponse(employee);
    }

    @Transactional(readOnly = true)
    public PageResponse<EmployeeResponse> list(UUID actorUserId, UUID tenantId, String search, String department,
                                               EmploymentStatus status, int page, int size,
                                               String sortField, String direction) {
        tenantAccessService.requireActiveTenantMembership(actorUserId, tenantId);
        rbacService.requirePermission(actorUserId, tenantId, "EMPLOYEE_READ");
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE",
                    "Page must be non-negative and size must be between 1 and 100.");
        }
        if (search != null && search.trim().length() > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SEARCH", "Search text cannot exceed 100 characters.");
        }
        String sort = sortField == null || sortField.isBlank() ? "employeeNumber" : sortField;
        if (!SORT_FIELDS.contains(sort)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SORT", "The requested sort field is not supported.");
        }
        Sort.Direction sortDirection = "desc".equalsIgnoreCase(direction) ? Sort.Direction.DESC
                : "asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : null;
        if (sortDirection == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SORT", "Sort direction must be asc or desc.");
        }
        String normalizedSearch = normalizeOptional(search);
        String normalizedDepartment = normalizeOptional(department);
        return PageResponse.from(employeeRepository.search(tenantId,
                normalizedSearch == null ? "" : normalizedSearch,
                normalizedDepartment == null ? "" : normalizedDepartment, status,
                PageRequest.of(page, size, Sort.by(sortDirection, sort)))
                .map(EmployeeService::toResponse));
    }

    @Transactional
    public EmployeeResponse updateStatus(UUID actorUserId, UUID tenantId, UUID employeeId, EmploymentStatus status) {
        rbacService.requirePermission(actorUserId, tenantId, "EMPLOYEE_STATUS_MANAGE");
        Employee employee = findEmployee(tenantId, employeeId);
        employee.setEmploymentStatus(status);
        return toResponse(employeeRepository.save(employee));
    }

    private TenantMembership requireActiveMembership(UUID tenantId, UUID membershipId) {
        TenantMembership membership = membershipRepository.findByTenantIdAndId(tenantId, membershipId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MEMBERSHIP",
                        "The employee must be linked to a membership in this tenant."));
        if (membership.getStatus() != MembershipStatus.ACTIVE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INACTIVE_MEMBERSHIP",
                    "The employee must belong to an active tenant membership.");
        }
        return membership;
    }

    private UUID validateManager(UUID tenantId, UUID employeeId, UUID requestedManagerId) {
        if (requestedManagerId == null) {
            return null;
        }
        if (requestedManagerId.equals(employeeId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MANAGER", "An employee cannot manage themselves.");
        }
        Employee manager = employeeRepository.findByTenantIdAndId(tenantId, requestedManagerId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MANAGER",
                        "The manager must be an employee in the same tenant."));
        requireActiveMembership(tenantId, manager.getMembershipId());
        if (manager.getEmploymentStatus() != EmploymentStatus.ACTIVE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MANAGER", "The manager must be active.");
        }
        Set<UUID> visited = new HashSet<>();
        UUID ancestorId = requestedManagerId;
        while (ancestorId != null) {
            if (ancestorId.equals(employeeId)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "MANAGER_CYCLE", "The manager assignment would create a circular hierarchy.");
            }
            if (!visited.add(ancestorId)) {
                throw new ApiException(HttpStatus.CONFLICT, "MANAGER_HIERARCHY_INVALID", "The existing manager hierarchy contains a cycle.");
            }
            Employee ancestor = employeeRepository.findByTenantIdAndId(tenantId, ancestorId)
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MANAGER",
                            "The manager hierarchy is invalid."));
            ancestorId = ancestor.getManagerEmployeeId();
        }
        return requestedManagerId;
    }

    private Employee findEmployee(UUID tenantId, UUID employeeId) {
        return employeeRepository.findByTenantIdAndId(tenantId, employeeId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND",
                        "The requested employee was not found."));
    }

    private static String normalizeEmployeeNumber(String value) {
        String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (normalized.isEmpty() || normalized.length() > 60) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EMPLOYEE_NUMBER",
                    "Employee number must contain between 1 and 60 characters.");
        }
        return normalized;
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static EmployeeResponse toResponse(Employee employee) {
        return new EmployeeResponse(employee.getId(), employee.getTenantId(), employee.getMembershipId(),
                employee.getEmployeeNumber(), employee.getDepartment(), employee.getJobTitle(),
                employee.getManagerEmployeeId(), employee.getEmploymentStatus(), employee.getStartDate(),
                employee.getCreatedAt(), employee.getUpdatedAt());
    }

}
