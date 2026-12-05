package com.flowforge.backend.rbac.repository;

import com.flowforge.backend.rbac.entity.MembershipRole;
import com.flowforge.backend.rbac.entity.MembershipRoleId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface MembershipRoleRepository extends JpaRepository<MembershipRole, MembershipRoleId> {

    List<MembershipRole> findByTenantIdAndMembershipId(UUID tenantId, UUID membershipId);

    boolean existsByTenantIdAndMembershipIdAndRoleId(UUID tenantId, UUID membershipId, UUID roleId);

    void deleteByTenantIdAndMembershipIdAndRoleId(UUID tenantId, UUID membershipId, UUID roleId);

    @Query("select count(mr) from MembershipRole mr join Role r on r.id = mr.roleId " +
            "join TenantMembership m on m.id = mr.membershipId " +
            "where mr.tenantId = :tenantId and r.code = :roleCode " +
            "and m.status = com.flowforge.backend.membership.entity.MembershipStatus.ACTIVE")
    long countActiveMembershipsWithRole(@Param("tenantId") UUID tenantId, @Param("roleCode") String roleCode);

    @Query("select distinct r.code from MembershipRole mr join Role r on r.id = mr.roleId " +
            "where mr.tenantId = :tenantId and mr.membershipId = :membershipId order by r.code")
    List<String> findRoleCodes(@Param("tenantId") UUID tenantId, @Param("membershipId") UUID membershipId);

    @Query("select distinct p.code from MembershipRole mr join Role r on r.id = mr.roleId " +
            "join RolePermission rp on rp.roleId = r.id join Permission p on p.id = rp.permissionId " +
            "where mr.tenantId = :tenantId and mr.membershipId = :membershipId order by p.code")
    List<String> findPermissionCodes(@Param("tenantId") UUID tenantId, @Param("membershipId") UUID membershipId);

    @Query("select count(mr) from MembershipRole mr join Role r on r.id = mr.roleId " +
            "where mr.tenantId = :tenantId and mr.membershipId = :membershipId and r.code = :roleCode")
    long countMembershipRole(@Param("tenantId") UUID tenantId, @Param("membershipId") UUID membershipId,
                             @Param("roleCode") String roleCode);

    @Query("select count(mr) from MembershipRole mr join Role r on r.id = mr.roleId " +
            "join RolePermission rp on rp.roleId = r.id join Permission p on p.id = rp.permissionId " +
            "where mr.tenantId = :tenantId and mr.membershipId = :membershipId " +
            "and r.tenantId = :tenantId and p.code = :permissionCode")
    long countMembershipPermission(@Param("tenantId") UUID tenantId, @Param("membershipId") UUID membershipId,
                                   @Param("permissionCode") String permissionCode);
}
