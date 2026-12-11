package com.flowforge.backend.workflow.repository;

import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;

public interface WorkflowInstanceStatusCountProjection {
    WorkflowInstanceStatus getStatus();

    long getCount();
}
