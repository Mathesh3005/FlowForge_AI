package com.flowforge.backend.workflow.dto;

import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;

public record WorkflowInstanceStatusCountResponse(WorkflowInstanceStatus status, long count) { }
