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

    @Query(value = "select m.id as id, m.tenantId as tenantId, m.userId as userId, " +
            "u.email as email, u.displayName as displayName, m.status as status, " +
            "m.joinedAt as joinedAt, m.createdAt as createdAt, m.updatedAt as updatedAt " +
            "from TenantMembership m join User u on u.id = m.userId where m.tenantId = :tenantId",
            countQuery = "select count(m) from TenantMembership m join User u on u.id = m.userId " +
                    "where m.tenantId = :tenantId")
    Page<MembershipListProjection> findPageWithUserByTenantId(@Param("tenantId") UUID tenantId, Pageable pageable);

    @Query(value = "select m.id as membershipId, m.tenantId as tenantId, t.name as tenantName, " +
            "m.status as status from TenantMembership m join Tenant t on t.id = m.tenantId " +
            "where m.userId = :userId",
            countQuery = "select count(m) from TenantMembership m where m.userId = :userId")
    Page<CurrentUserMembershipProjection> findCurrentUserMemberships(@Param("userId") UUID userId,
                                                                      Pageable pageable);

    boolean existsByTenantIdAndUserIdAndStatus(UUID tenantId, UUID userId, MembershipStatus status);

    @Query("select count(m) from TenantMembership m where m.tenantId = :tenantId and m.status = com.flowforge.backend.membership.entity.MembershipStatus.ACTIVE")
    long countActiveByTenantId(@Param("tenantId") UUID tenantId);
}
