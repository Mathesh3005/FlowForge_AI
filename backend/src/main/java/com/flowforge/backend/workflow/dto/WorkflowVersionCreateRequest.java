package com.flowforge.backend.workflow.dto;

import java.util.UUID;

public record WorkflowVersionCreateRequest(UUID sourceVersionId) {
}
