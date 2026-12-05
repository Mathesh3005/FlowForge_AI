package com.flowforge.backend.membership.dto;

import com.flowforge.backend.membership.entity.MembershipStatus;
import jakarta.validation.constraints.NotNull;

public record MembershipStatusRequest(@NotNull MembershipStatus status) {
}
