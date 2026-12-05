package com.flowforge.backend.employee.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

public record EmployeeCreateRequest(
        @NotNull UUID membershipId,
        @NotBlank @Size(max = 60) String employeeNumber,
        @Size(max = 120) String department,
        @Size(max = 120) String jobTitle,
        UUID managerEmployeeId,
        LocalDate startDate
) {
}
