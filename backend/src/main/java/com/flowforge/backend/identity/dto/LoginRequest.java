package com.flowforge.backend.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "Email is required.")
        @Email(message = "Email must be valid.")
        @Size(max = 320, message = "Email cannot exceed 320 characters.")
        String email,

        @NotBlank(message = "Password is required.")
        String password
) {
}
