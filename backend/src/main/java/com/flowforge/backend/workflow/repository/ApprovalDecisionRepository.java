package com.flowforge.backend.workflow.repository;

import com.flowforge.backend.workflow.entity.ApprovalDecision;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ApprovalDecisionRepository extends JpaRepository<ApprovalDecision, UUID> {

    List<ApprovalDecision> findByTenantIdAndApprovalTaskIdOrderByDecidedAtAsc(UUID tenantId, UUID approvalTaskId);
}
