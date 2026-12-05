package com.flowforge.backend.employee.controller;

import com.flowforge.backend.common.dto.PageResponse;
import com.flowforge.backend.employee.dto.EmployeeCreateRequest;
import com.flowforge.backend.employee.dto.EmployeeResponse;
import com.flowforge.backend.employee.dto.EmployeeStatusRequest;
import com.flowforge.backend.employee.dto.EmployeeUpdateRequest;
import com.flowforge.backend.employee.entity.EmploymentStatus;
import com.flowforge.backend.employee.service.EmployeeService;
import com.flowforge.backend.identity.service.IdentityPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/employees")
public class EmployeeController {

    private final EmployeeService employeeService;

    public EmployeeController(EmployeeService employeeService) {
        this.employeeService = employeeService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'EMPLOYEE_CREATE')")
    public EmployeeResponse create(@PathVariable UUID tenantId, @Valid @RequestBody EmployeeCreateRequest request,
                                   @AuthenticationPrincipal IdentityPrincipal principal) {
        return employeeService.create(principal.getUserId(), tenantId, request);
    }

    @PutMapping("/{employeeId}")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'EMPLOYEE_UPDATE')")
    public EmployeeResponse update(@PathVariable UUID tenantId, @PathVariable UUID employeeId,
                                   @Valid @RequestBody EmployeeUpdateRequest request,
                                   @AuthenticationPrincipal IdentityPrincipal principal) {
        return employeeService.update(principal.getUserId(), tenantId, employeeId, request);
    }

    @GetMapping("/{employeeId}")
    public EmployeeResponse get(@PathVariable UUID tenantId, @PathVariable UUID employeeId,
                               @AuthenticationPrincipal IdentityPrincipal principal) {
        return employeeService.get(principal.getUserId(), tenantId, employeeId);
    }

    @GetMapping
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'EMPLOYEE_READ')")
    public PageResponse<EmployeeResponse> list(@PathVariable UUID tenantId,
                                               @RequestParam(required = false) String search,
                                               @RequestParam(required = false) String department,
                                               @RequestParam(required = false) EmploymentStatus status,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size,
                                               @RequestParam(defaultValue = "employeeNumber") String sort,
                                               @RequestParam(defaultValue = "asc") String direction,
                                               @AuthenticationPrincipal IdentityPrincipal principal) {
        return employeeService.list(principal.getUserId(), tenantId, search, department, status, page, size,
                sort, direction);
    }

    @PatchMapping("/{employeeId}/status")
    @PreAuthorize("@tenantAuthorization.hasPermission(#p0, authentication, 'EMPLOYEE_STATUS_MANAGE')")
    public EmployeeResponse updateStatus(@PathVariable UUID tenantId, @PathVariable UUID employeeId,
                                         @Valid @RequestBody EmployeeStatusRequest request,
                                         @AuthenticationPrincipal IdentityPrincipal principal) {
        return employeeService.updateStatus(principal.getUserId(), tenantId, employeeId, request.status());
    }
}
