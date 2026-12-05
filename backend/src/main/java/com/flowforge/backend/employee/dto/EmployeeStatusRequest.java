package com.flowforge.backend.employee.dto;

import com.flowforge.backend.employee.entity.EmploymentStatus;
import jakarta.validation.constraints.NotNull;

public record EmployeeStatusRequest(@NotNull EmploymentStatus status) {
}
