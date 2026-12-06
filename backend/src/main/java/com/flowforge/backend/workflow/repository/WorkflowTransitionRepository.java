package com.flowforge.backend.workflow.repository;

import com.flowforge.backend.workflow.entity.WorkflowTransition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowTransitionRepository extends JpaRepository<WorkflowTransition, UUID> {

    Optional<WorkflowTransition> findByTenantIdAndWorkflowVersionIdAndId(UUID tenantId, UUID workflowVersionId,
                                                                          UUID id);

    List<WorkflowTransition> findByTenantIdAndWorkflowVersionIdOrderByPriorityAsc(UUID tenantId,
                                                                                   UUID workflowVersionId);

    List<WorkflowTransition> findByTenantIdAndWorkflowVersionIdAndSourceStepIdOrderByPriorityAsc(
            UUID tenantId, UUID workflowVersionId, UUID sourceStepId);

    void deleteByTenantIdAndWorkflowVersionId(UUID tenantId, UUID workflowVersionId);
}
