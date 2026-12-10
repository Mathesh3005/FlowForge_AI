package com.flowforge.backend.audit.service;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class AuditEventServiceTest {

    @Test
    void metadataAllowlistDropsCredentialsPromptsPayloadsAndUnknownFields() {
        Map<String, Object> metadata = AuditEventService.sanitizeMetadata(Map.of(
                "roleCode", "AUDITOR",
                "permissionCodes", Set.of("ROLE_READ", "AUDIT_READ"),
                "password", "never-store-this",
                "prompt", "private prompt",
                "payload", Map.of("secret", "private data"),
                "accessType", "PAYLOAD_READ"));

        assertEquals(Map.of("roleCode", "AUDITOR", "permissionCodes", List.of("AUDIT_READ", "ROLE_READ"),
                "accessType", "PAYLOAD_READ"), metadata);
        assertFalse(metadata.toString().contains("never-store-this"));
        assertFalse(metadata.containsKey("prompt"));
        assertFalse(metadata.containsKey("payload"));
    }

    @Test
    void rejectsWholePermissionListWhenAnyEntryIsNotASafeCode() {
        Map<String, Object> metadata = AuditEventService.sanitizeMetadata(
                Map.of("permissionCodes", List.of("ROLE_READ", "secret=value")));

        assertEquals(Map.of(), metadata);
    }
}