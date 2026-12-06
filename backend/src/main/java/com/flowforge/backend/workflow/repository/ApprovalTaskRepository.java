package com.flowforge.backend.workflow.repository;

import com.flowforge.backend.workflow.entity.ApprovalTask;
import com.flowforge.backend.workflow.entity.ApprovalTaskStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ApprovalTaskRepository extends JpaRepository<ApprovalTask, UUID> {

    Optional<ApprovalTask> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<ApprovalTask> findByTenantIdAndStepExecutionId(UUID tenantId, UUID stepExecutionId);

    Optional<ApprovalTask> findByStepExecutionId(UUID stepExecutionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from ApprovalTask t where t.tenantId = :tenantId and t.id = :id")
    Optional<ApprovalTask> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("select t from ApprovalTask t where t.tenantId = :tenantId and t.status = :status " +
            "and (t.assignedToMembershipId = :membershipId or t.assignedRoleCode in :roleCodes)")
    Page<ApprovalTask> findInbox(@Param("tenantId") UUID tenantId, @Param("status") ApprovalTaskStatus status,
                                 @Param("membershipId") UUID membershipId,
                                 @Param("roleCodes") java.util.Collection<String> roleCodes, Pageable pageable);
}
