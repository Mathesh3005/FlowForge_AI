package com.flowforge.backend.workflow.repository;

import java.util.UUID;

public interface LatestWorkflowVersionProjection {

    UUID getWorkflowDefinitionId();

    Integer getVersionNumber();
}