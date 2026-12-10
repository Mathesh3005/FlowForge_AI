package com.flowforge.backend.audit.repository;

import com.flowforge.backend.audit.entity.AuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {

    Page<AuditEvent> findByTenantIdOrderByOccurredAtDescIdDesc(UUID tenantId, Pageable pageable);
}