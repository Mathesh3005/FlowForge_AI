package com.flowforge.backend.rbac.repository;

import com.flowforge.backend.rbac.entity.Permission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface PermissionRepository extends JpaRepository<Permission, UUID> {

    List<Permission> findByCodeIn(Set<String> codes);

    List<Permission> findAllByOrderByCode();
}
