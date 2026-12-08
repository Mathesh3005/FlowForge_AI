package com.flowforge.backend.workflow.repository;

import com.flowforge.backend.workflow.entity.StepAttempt;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StepAttemptRepository extends JpaRepository<StepAttempt, UUID> {

    List<StepAttempt> findByTenantIdAndStepExecutionIdOrderByAttemptNumberAsc(UUID tenantId, UUID stepExecutionId);

    Optional<StepAttempt> findByTenantIdAndStepExecutionIdAndAttemptNumber(UUID tenantId, UUID stepExecutionId,
                                                                            int attemptNumber);

    @Query(value = "select attempt from StepAttempt attempt, StepExecution execution " +
            "where attempt.tenantId = :tenantId and execution.tenantId = :tenantId " +
            "and execution.workflowInstanceId = :instanceId and execution.id = attempt.stepExecutionId " +
            "order by execution.createdAt asc, attempt.attemptNumber asc",
            countQuery = "select count(attempt) from StepAttempt attempt, StepExecution execution " +
                    "where attempt.tenantId = :tenantId and execution.tenantId = :tenantId " +
                    "and execution.workflowInstanceId = :instanceId and execution.id = attempt.stepExecutionId")
    Page<StepAttempt> findByTenantIdAndWorkflowInstanceIdOrderByExecutionAndAttempt(
            @Param("tenantId") UUID tenantId, @Param("instanceId") UUID instanceId, Pageable pageable);
}
