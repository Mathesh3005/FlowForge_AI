package com.flowforge.backend.workflow.repository;

import com.flowforge.backend.workflow.entity.StepAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StepAttemptRepository extends JpaRepository<StepAttempt, UUID> {

    List<StepAttempt> findByTenantIdAndStepExecutionIdOrderByAttemptNumberAsc(UUID tenantId, UUID stepExecutionId);

    Optional<StepAttempt> findByTenantIdAndStepExecutionIdAndAttemptNumber(UUID tenantId, UUID stepExecutionId,
                                                                            int attemptNumber);
}
