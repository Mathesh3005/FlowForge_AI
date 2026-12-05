package com.flowforge.backend.rbac.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Set;

public record RolePermissionRequest(@NotNull Set<@NotBlank @Size(max = 120) String> permissions) {
}
