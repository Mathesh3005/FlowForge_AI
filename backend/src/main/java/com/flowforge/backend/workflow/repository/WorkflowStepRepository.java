package com.flowforge.backend.workflow.repository;

import com.flowforge.backend.workflow.entity.WorkflowStep;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowStepRepository extends JpaRepository<WorkflowStep, UUID> {

    Optional<WorkflowStep> findByTenantIdAndWorkflowVersionIdAndId(UUID tenantId, UUID workflowVersionId, UUID id);

    List<WorkflowStep> findByTenantIdAndWorkflowVersionIdOrderByStepKey(UUID tenantId, UUID workflowVersionId);

    void deleteByTenantIdAndWorkflowVersionId(UUID tenantId, UUID workflowVersionId);
}
