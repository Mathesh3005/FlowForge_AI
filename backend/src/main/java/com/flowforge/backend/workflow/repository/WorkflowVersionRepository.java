package com.flowforge.backend.workflow.repository;

import com.flowforge.backend.workflow.entity.WorkflowVersion;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowVersionRepository extends JpaRepository<WorkflowVersion, UUID> {

    Optional<WorkflowVersion> findByTenantIdAndWorkflowDefinitionIdAndId(UUID tenantId,
                                                                           UUID workflowDefinitionId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from WorkflowVersion v where v.tenantId = :tenantId and v.workflowDefinitionId = :workflowId " +
            "and v.id = :versionId")
    Optional<WorkflowVersion> findForUpdate(@Param("tenantId") UUID tenantId,
                                            @Param("workflowId") UUID workflowId,
                                            @Param("versionId") UUID versionId);

    List<WorkflowVersion> findByTenantIdAndWorkflowDefinitionIdOrderByVersionNumberDesc(UUID tenantId,
                                                                                        UUID workflowDefinitionId);

    Optional<WorkflowVersion> findFirstByTenantIdAndWorkflowDefinitionIdOrderByVersionNumberDesc(UUID tenantId,
                                                                                                  UUID workflowDefinitionId);
}
