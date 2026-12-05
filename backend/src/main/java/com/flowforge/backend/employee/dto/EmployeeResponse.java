package com.flowforge.backend.employee.dto;

import com.flowforge.backend.employee.entity.EmploymentStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record EmployeeResponse(UUID id, UUID tenantId, UUID membershipId, String employeeNumber,
                               String department, String jobTitle, UUID managerEmployeeId,
                               EmploymentStatus employmentStatus, LocalDate startDate,
                               Instant createdAt, Instant updatedAt) {
}
