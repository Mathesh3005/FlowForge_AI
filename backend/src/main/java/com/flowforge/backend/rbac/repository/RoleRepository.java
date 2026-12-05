package com.flowforge.backend.rbac.repository;

import com.flowforge.backend.rbac.entity.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RoleRepository extends JpaRepository<Role, UUID> {

    Optional<Role> findByTenantIdAndCode(UUID tenantId, String code);

    Optional<Role> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Role> findByTenantIdOrderByCode(UUID tenantId);

    boolean existsByTenantIdAndCode(UUID tenantId, String code);
}
