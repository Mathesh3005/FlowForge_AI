package com.flowforge.backend.workflow.repository;

import com.flowforge.backend.workflow.entity.WorkflowDefinition;
import com.flowforge.backend.workflow.entity.WorkflowStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface WorkflowDefinitionRepository extends JpaRepository<WorkflowDefinition, UUID> {

    Optional<WorkflowDefinition> findByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from WorkflowDefinition d where d.tenantId = :tenantId and d.id = :id")
    Optional<WorkflowDefinition> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("select d from WorkflowDefinition d where d.tenantId = :tenantId " +
            "and (:status is null or d.status = :status) " +
            "and (:search = '' or lower(d.name) like lower(concat('%', :search, '%')) " +
            "or lower(coalesce(d.description, '')) like lower(concat('%', :search, '%'))) ")
    Page<WorkflowDefinition> search(@Param("tenantId") UUID tenantId, @Param("status") WorkflowStatus status,
                                    @Param("search") String search, Pageable pageable);
}
