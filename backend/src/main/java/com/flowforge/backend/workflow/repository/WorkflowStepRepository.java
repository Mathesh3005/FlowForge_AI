package com.flowforge.backend.workflow.repository;

import com.flowforge.backend.workflow.entity.WorkflowStep;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowStepRepository extends JpaRepository<WorkflowStep, UUID> {

    Optional<WorkflowStep> findByTenantIdAndWorkflowVersionIdAndId(UUID tenantId, UUID workflowVersionId, UUID id);

    List<WorkflowStep> findByTenantIdAndWorkflowVersionIdOrderByStepKey(UUID tenantId, UUID workflowVersionId);

    @Query("select s from WorkflowStep s where s.tenantId = :tenantId and s.workflowVersionId = :versionId " +
            "and s.type = com.flowforge.backend.workflow.entity.WorkflowStepType.START")
    List<WorkflowStep> findStartSteps(@Param("tenantId") UUID tenantId, @Param("versionId") UUID versionId);

    void deleteByTenantIdAndWorkflowVersionId(UUID tenantId, UUID workflowVersionId);
}
