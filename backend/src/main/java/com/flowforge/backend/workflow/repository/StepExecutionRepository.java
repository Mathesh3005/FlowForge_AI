package com.flowforge.backend.workflow.repository;

import com.flowforge.backend.workflow.entity.StepExecution;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StepExecutionRepository extends JpaRepository<StepExecution, UUID> {

    @Query(value = "select se.id from step_executions se " +
            "join workflow_instances wi on wi.tenant_id = se.tenant_id and wi.id = se.workflow_instance_id " +
            "where se.status in ('READY', 'PENDING') " +
            "and (se.available_at is null or se.available_at <= current_timestamp) " +
            "and wi.status = 'RUNNING' " +
            "order by coalesce(se.available_at, se.created_at), se.created_at " +
            "limit 1 for update of se skip locked", nativeQuery = true)
    Optional<UUID> lockNextEligibleExecutionId();

    @Query(value = "select se.id from step_executions se where se.status = 'RUNNING' " +
            "and se.lease_expires_at <= current_timestamp order by se.lease_expires_at limit 25", nativeQuery = true)
    List<UUID> findExpiredLeaseExecutionIds();

    Optional<StepExecution> findByTenantIdAndWorkflowInstanceIdAndId(UUID tenantId, UUID instanceId, UUID id);

    Optional<StepExecution> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<StepExecution> findByWorkflowInstanceIdAndWorkflowStepId(UUID instanceId, UUID stepId);

    Optional<StepExecution> findByTenantIdAndWorkflowInstanceIdAndWorkflowStepId(UUID tenantId, UUID instanceId,
                                                                                 UUID stepId);

    List<StepExecution> findByTenantIdAndWorkflowInstanceIdOrderByCreatedAtAsc(UUID tenantId, UUID instanceId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from StepExecution s where s.tenantId = :tenantId " +
            "and s.workflowInstanceId = :instanceId order by s.createdAt asc")
    List<StepExecution> findForUpdateByTenantIdAndWorkflowInstanceIdOrderByCreatedAtAsc(
            @Param("tenantId") UUID tenantId, @Param("instanceId") UUID instanceId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from StepExecution s where s.tenantId = :tenantId and s.id = :id")
    Optional<StepExecution> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
