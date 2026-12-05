package com.flowforge.backend.membership.repository;

import com.flowforge.backend.membership.entity.MembershipStatus;
import com.flowforge.backend.membership.entity.TenantMembership;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

import java.util.Optional;
import java.util.UUID;

public interface MembershipRepository extends JpaRepository<TenantMembership, UUID> {

    Optional<TenantMembership> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<TenantMembership> findByTenantIdAndUserId(UUID tenantId, UUID userId);

    Page<TenantMembership> findByTenantId(UUID tenantId, Pageable pageable);

    List<TenantMembership> findByUserIdOrderByCreatedAt(UUID userId);

    boolean existsByTenantIdAndUserIdAndStatus(UUID tenantId, UUID userId, MembershipStatus status);

    @Query("select count(m) from TenantMembership m where m.tenantId = :tenantId and m.status = com.flowforge.backend.membership.entity.MembershipStatus.ACTIVE")
    long countActiveByTenantId(@Param("tenantId") UUID tenantId);
}
