package com.flowforge.backend.identity.dto;

import com.flowforge.backend.identity.entity.UserStatus;

import java.util.UUID;

public record RegistrationResponse(UUID userId, String email, UserStatus status) {
}
