package com.flowforge.backend.tenant.repository;

import com.flowforge.backend.tenant.entity.Tenant;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import java.util.UUID;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Tenant t where t.id = :tenantId")
    Optional<Tenant> findByIdForUpdate(@Param("tenantId") UUID tenantId);

    boolean existsBySlug(String slug);

    @Query("select t from Tenant t join TenantMembership m on m.tenantId = t.id " +
            "where m.userId = :userId and m.status = com.flowforge.backend.membership.entity.MembershipStatus.ACTIVE")
    Page<Tenant> findAccessibleToUser(@Param("userId") UUID userId, Pageable pageable);
}
