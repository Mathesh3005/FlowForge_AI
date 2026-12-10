package com.flowforge.backend.workflow.repository;

import com.flowforge.backend.workflow.entity.WorkflowVersion;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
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

    Page<WorkflowVersion> findByTenantIdAndWorkflowDefinitionIdOrderByVersionNumberDesc(UUID tenantId,
                                                                                          UUID workflowDefinitionId,
                                                                                          Pageable pageable);

    @Query("select v.workflowDefinitionId as workflowDefinitionId, max(v.versionNumber) as versionNumber " +
            "from WorkflowVersion v where v.tenantId = :tenantId " +
            "and v.workflowDefinitionId in :workflowDefinitionIds group by v.workflowDefinitionId")
    List<LatestWorkflowVersionProjection> findLatestVersionNumbers(
            @Param("tenantId") UUID tenantId,
            @Param("workflowDefinitionIds") Collection<UUID> workflowDefinitionIds);

    Optional<WorkflowVersion> findFirstByTenantIdAndWorkflowDefinitionIdOrderByVersionNumberDesc(UUID tenantId,
                                                                                                  UUID workflowDefinitionId);
}
