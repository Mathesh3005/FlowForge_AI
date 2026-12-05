package com.flowforge.backend.employee.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "employees", uniqueConstraints = {
        @UniqueConstraint(name = "uq_employees_tenant_number", columnNames = {"tenant_id", "employee_number"}),
        @UniqueConstraint(name = "uq_employees_tenant_membership", columnNames = {"tenant_id", "membership_id"}),
        @UniqueConstraint(name = "uq_employees_tenant_id", columnNames = {"tenant_id", "id"})
})
public class Employee {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "membership_id", nullable = false)
    private UUID membershipId;

    @Column(name = "employee_number", nullable = false, length = 60)
    private String employeeNumber;

    @Column(length = 120)
    private String department;

    @Column(name = "job_title", length = 120)
    private String jobTitle;

    @Column(name = "manager_employee_id")
    private UUID managerEmployeeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_status", nullable = false, length = 20)
    private EmploymentStatus employmentStatus;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Employee() {
    }

    public Employee(UUID tenantId, UUID membershipId, String employeeNumber, String department,
                    String jobTitle, UUID managerEmployeeId, LocalDate startDate) {
        this.tenantId = tenantId;
        this.membershipId = membershipId;
        this.employeeNumber = employeeNumber;
        this.department = department;
        this.jobTitle = jobTitle;
        this.managerEmployeeId = managerEmployeeId;
        this.startDate = startDate;
        this.employmentStatus = EmploymentStatus.ACTIVE;
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        createdAt = createdAt == null ? now : createdAt;
        updatedAt = now;
        employmentStatus = employmentStatus == null ? EmploymentStatus.ACTIVE : employmentStatus;
    }

    @PreUpdate
    protected void onUpdate() { updatedAt = Instant.now(); }

    public void update(String employeeNumber, String department, String jobTitle, UUID managerEmployeeId, LocalDate startDate) {
        this.employeeNumber = employeeNumber;
        this.department = department;
        this.jobTitle = jobTitle;
        this.managerEmployeeId = managerEmployeeId;
        this.startDate = startDate;
    }

    public void setEmploymentStatus(EmploymentStatus status) { this.employmentStatus = status; }
    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getMembershipId() { return membershipId; }
    public String getEmployeeNumber() { return employeeNumber; }
    public String getDepartment() { return department; }
    public String getJobTitle() { return jobTitle; }
    public UUID getManagerEmployeeId() { return managerEmployeeId; }
    public EmploymentStatus getEmploymentStatus() { return employmentStatus; }
    public LocalDate getStartDate() { return startDate; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
