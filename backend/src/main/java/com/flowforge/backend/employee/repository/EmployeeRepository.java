package com.flowforge.backend.employee.repository;

import com.flowforge.backend.employee.entity.Employee;
import com.flowforge.backend.employee.entity.EmploymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface EmployeeRepository extends JpaRepository<Employee, UUID> {

    Optional<Employee> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<Employee> findByTenantIdAndMembershipId(UUID tenantId, UUID membershipId);

    boolean existsByTenantIdAndEmployeeNumber(UUID tenantId, String employeeNumber);

    @Query("select e from Employee e where e.tenantId = :tenantId " +
            "and (:department = '' or lower(e.department) = lower(:department)) " +
            "and (:status is null or e.employmentStatus = :status) " +
            "and (:search = '' or lower(e.employeeNumber) like lower(concat('%', :search, '%')) " +
            "or lower(coalesce(e.department, '')) like lower(concat('%', :search, '%')) " +
            "or lower(coalesce(e.jobTitle, '')) like lower(concat('%', :search, '%'))) ")
    Page<Employee> search(@Param("tenantId") UUID tenantId, @Param("search") String search,
                          @Param("department") String department,
                          @Param("status") EmploymentStatus status, Pageable pageable);
}
