package com.flowforge.backend.employee;

import com.flowforge.backend.employee.dto.EmployeeCreateRequest;
import com.flowforge.backend.employee.dto.EmployeeStatusRequest;
import com.flowforge.backend.employee.dto.EmployeeUpdateRequest;
import com.flowforge.backend.employee.entity.EmploymentStatus;
import com.flowforge.backend.integration.AuthenticatedApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "flowforge.identity.registration-enabled=true")
@AutoConfigureMockMvc
class EmployeeManagementIntegrationTest extends AuthenticatedApiIntegrationTest {

    @Test
    void createsFiltersAndPaginatesEmployeesAndRejectsDuplicateNumbers() throws Exception {
        TestUser administrator = createUser();
        UUID tenantId = createTenant(administrator);
        TestUser managerUser = createUser();
        UUID managerMembershipId = invite(administrator, tenantId, managerUser);
        acceptInvitation(managerUser, tenantId, managerMembershipId);
        UUID managerId = createEmployee(administrator, tenantId, managerMembershipId,
                "M-1", "Finance", null);

        TestUser employeeUser = createUser();
        UUID employeeMembershipId = invite(administrator, tenantId, employeeUser);
        acceptInvitation(employeeUser, tenantId, employeeMembershipId);
        UUID employeeId = createEmployee(administrator, tenantId, employeeMembershipId,
                "E-1", "Finance", managerId);

        mockMvc.perform(post("/api/v1/tenants/{tenantId}/employees", tenantId)
                        .session(administrator.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new EmployeeCreateRequest(employeeMembershipId, "m-1", "Finance", null, null, null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMPLOYEE_NUMBER_IN_USE"));

        MvcResult page = mockMvc.perform(get("/api/v1/tenants/{tenantId}/employees", tenantId)
                        .session(administrator.session())
                        .param("department", "Finance")
                        .param("status", "ACTIVE")
                        .param("page", "0")
                        .param("size", "1")
                        .param("sort", "employeeNumber")
                        .param("direction", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andReturn();
        UUID firstPageEmployeeId = UUID.fromString(objectMapper.readTree(page.getResponse().getContentAsString())
                .path("content").get(0).path("id").asString());
        org.junit.jupiter.api.Assertions.assertNotNull(firstPageEmployeeId);

        mockMvc.perform(get("/api/v1/tenants/{tenantId}/employees", tenantId)
                        .session(administrator.session())
                        .param("search", "M-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(managerId.toString()));

        mockMvc.perform(put("/api/v1/tenants/{tenantId}/employees/{employeeId}", tenantId, managerId)
                        .session(administrator.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new EmployeeUpdateRequest("M-1", "Finance", null, employeeId, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MANAGER_CYCLE"));
        mockMvc.perform(put("/api/v1/tenants/{tenantId}/employees/{employeeId}", tenantId, managerId)
                        .session(administrator.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new EmployeeUpdateRequest("M-1", "Finance", null, managerId, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_MANAGER"));

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/employees/{employeeId}/status", tenantId, employeeId)
                        .session(administrator.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new EmployeeStatusRequest(EmploymentStatus.INACTIVE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employmentStatus").value("INACTIVE"));
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/employees", tenantId)
                        .session(administrator.session()).param("status", "INACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void rejectsManagerFromAnotherTenant() throws Exception {
        TestUser firstAdministrator = createUser();
        UUID firstTenantId = createTenant(firstAdministrator);
        TestUser secondAdministrator = createUser();
        UUID secondTenantId = createTenant(secondAdministrator);

        UUID foreignManagerId = createEmployee(secondAdministrator, secondTenantId,
                currentMembershipId(secondAdministrator), "FOREIGN-1", "Operations", null);
        TestUser localEmployee = createUser();
        UUID localMembershipId = invite(firstAdministrator, firstTenantId, localEmployee);
        acceptInvitation(localEmployee, firstTenantId, localMembershipId);

        mockMvc.perform(post("/api/v1/tenants/{tenantId}/employees", firstTenantId)
                        .session(firstAdministrator.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new EmployeeCreateRequest(localMembershipId,
                                "LOCAL-1", "Operations", null, foreignManagerId, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_MANAGER"));
    }

    private UUID createEmployee(TestUser administrator, UUID tenantId, UUID membershipId,
                                String employeeNumber, String department, UUID managerId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/tenants/{tenantId}/employees", tenantId)
                        .session(administrator.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new EmployeeCreateRequest(membershipId,
                                employeeNumber, department, "Analyst", managerId, null))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asString());
    }
}
