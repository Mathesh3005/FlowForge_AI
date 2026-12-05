package com.flowforge.backend.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegistrationRequest(
        @NotBlank(message = "Display name is required.")
        @Size(max = 160, message = "Display name cannot exceed 160 characters.")
        String displayName,

        @NotBlank(message = "Email is required.")
        @Email(message = "Email must be valid.")
        @Size(max = 320, message = "Email cannot exceed 320 characters.")
        String email,

        @NotBlank(message = "Password is required.")
        @Size(min = 12, message = "Password must contain at least 12 characters.")
        String password
) {
}
