package com.flowforge.backend.rbac.repository;

import com.flowforge.backend.rbac.entity.RolePermission;
import com.flowforge.backend.rbac.entity.RolePermissionId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Collection;
import java.util.UUID;

public interface RolePermissionRepository extends JpaRepository<RolePermission, RolePermissionId> {

    List<RolePermission> findByRoleId(UUID roleId);

    @Query("select p.code from RolePermission rp join Permission p on p.id = rp.permissionId " +
            "where rp.roleId = :roleId order by p.code")
    List<String> findPermissionCodesByRoleId(@Param("roleId") UUID roleId);

    @Query("select distinct rp.roleId as roleId, p.code as code " +
            "from RolePermission rp join Role r on r.id = rp.roleId " +
            "join Permission p on p.id = rp.permissionId where r.tenantId = :tenantId " +
            "order by rp.roleId, p.code")
    List<RolePermissionCodeProjection> findPermissionCodesByTenantId(@Param("tenantId") UUID tenantId);

    @Query("select distinct rp.roleId as roleId, p.code as code from RolePermission rp " +
            "join Permission p on p.id = rp.permissionId where rp.roleId in :roleIds order by rp.roleId, p.code")
    List<RolePermissionCodeProjection> findPermissionCodesByRoleIds(@Param("roleIds") Collection<UUID> roleIds);

    void deleteByRoleId(UUID roleId);

    boolean existsByRoleIdAndPermissionId(UUID roleId, UUID permissionId);

    interface RolePermissionCodeProjection {
        UUID getRoleId();

        String getCode();
    }
}
