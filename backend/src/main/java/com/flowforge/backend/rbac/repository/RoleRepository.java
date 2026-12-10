package com.flowforge.backend.rbac.repository;

import com.flowforge.backend.rbac.entity.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface RoleRepository extends JpaRepository<Role, UUID> {

    Optional<Role> findByTenantIdAndCode(UUID tenantId, String code);

    Optional<Role> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Role> findByTenantIdOrderByCode(UUID tenantId);

    List<Role> findByTenantIdAndCodeIn(UUID tenantId, Collection<String> codes);

    boolean existsByTenantIdAndCode(UUID tenantId, String code);
}
