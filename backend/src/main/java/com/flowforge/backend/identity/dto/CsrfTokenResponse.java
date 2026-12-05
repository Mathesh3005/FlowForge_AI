package com.flowforge.backend.identity.dto;

public record CsrfTokenResponse(String headerName, String token) {
}
