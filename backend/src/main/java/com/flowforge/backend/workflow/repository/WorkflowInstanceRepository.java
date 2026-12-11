package com.flowforge.backend.workflow.repository;

import com.flowforge.backend.workflow.entity.WorkflowInstance;
import com.flowforge.backend.workflow.entity.WorkflowInstanceStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowInstanceRepository extends JpaRepository<WorkflowInstance, UUID> {

    Optional<WorkflowInstance> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<WorkflowInstance> findByTenantIdAndRequestedByMembershipIdAndIdempotencyKey(
            UUID tenantId, UUID requestedByMembershipId, String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from WorkflowInstance i where i.tenantId = :tenantId and i.id = :id")
    Optional<WorkflowInstance> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("select i from WorkflowInstance i where i.tenantId = :tenantId " +
            "and (:status is null or i.status = :status) " +
            "and (:workflowId is null or i.workflowDefinitionId = :workflowId) " +
            "and (:requesterId is null or i.requestedByMembershipId = :requesterId)")
    Page<WorkflowInstance> search(@Param("tenantId") UUID tenantId,
                                  @Param("status") WorkflowInstanceStatus status,
                                  @Param("workflowId") UUID workflowId,
                                  @Param("requesterId") UUID requesterId, Pageable pageable);

    @Query("select i.status as status, count(i) as count from WorkflowInstance i " +
            "where i.tenantId = :tenantId group by i.status")
    List<WorkflowInstanceStatusCountProjection> countStatusesByTenantId(@Param("tenantId") UUID tenantId);
}
