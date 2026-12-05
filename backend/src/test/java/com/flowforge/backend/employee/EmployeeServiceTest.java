package com.flowforge.backend.employee;

import com.flowforge.backend.common.exception.ApiException;
import com.flowforge.backend.common.tenant.TenantAccessService;
import com.flowforge.backend.employee.dto.EmployeeUpdateRequest;
import com.flowforge.backend.employee.entity.Employee;
import com.flowforge.backend.employee.repository.EmployeeRepository;
import com.flowforge.backend.employee.service.EmployeeService;
import com.flowforge.backend.membership.repository.MembershipRepository;
import com.flowforge.backend.rbac.service.RbacService;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmployeeServiceTest {

    @Test
    void preventsAnEmployeeFromManagingThemself() {
        EmployeeRepository employeeRepository = mock(EmployeeRepository.class);
        MembershipRepository membershipRepository = mock(MembershipRepository.class);
        TenantAccessService tenantAccessService = mock(TenantAccessService.class);
        RbacService rbacService = mock(RbacService.class);
        EmployeeService service = new EmployeeService(employeeRepository, membershipRepository,
                tenantAccessService, rbacService);
        UUID actorId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID employeeId = UUID.randomUUID();
        Employee employee = new Employee(tenantId, UUID.randomUUID(), "E-1", null, null, null, null);
        when(employeeRepository.findByTenantIdAndId(tenantId, employeeId)).thenReturn(Optional.of(employee));

        ApiException exception = assertThrows(ApiException.class,
                () -> service.update(actorId, tenantId, employeeId,
                        new EmployeeUpdateRequest("E-1", null, null, employeeId, null)));

        assertEquals(400, exception.getStatus().value());
        assertEquals("INVALID_MANAGER", exception.getCode());
    }
}
