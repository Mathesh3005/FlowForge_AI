-- V3: Create Employee Directory

CREATE TABLE employees (
                           id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                           tenant_id UUID NOT NULL,
                           membership_id UUID NOT NULL,

                           employee_number VARCHAR(60) NOT NULL,
                           department VARCHAR(120),
                           job_title VARCHAR(120),

                           manager_employee_id UUID,

                           employment_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',

                           start_date DATE,

                           created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                           updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    -- Membership must belong to the same tenant.
                           CONSTRAINT fk_employees_membership
                               FOREIGN KEY (tenant_id, membership_id)
                                   REFERENCES tenant_memberships(tenant_id, id)
                                   ON DELETE RESTRICT,

    -- Employee number must be unique within a tenant.
                           CONSTRAINT uq_employees_tenant_number
                               UNIQUE (tenant_id, employee_number),

    -- One employee profile per membership in a tenant.
                           CONSTRAINT uq_employees_tenant_membership
                               UNIQUE (tenant_id, membership_id),

    -- Required for tenant-safe manager relationship.
                           CONSTRAINT uq_employees_tenant_id
                               UNIQUE (tenant_id, id),

    -- Manager must belong to the same tenant.
                           CONSTRAINT fk_employees_manager
                               FOREIGN KEY (tenant_id, manager_employee_id)
                                   REFERENCES employees(tenant_id, id)
                                   ON DELETE RESTRICT,

                           CONSTRAINT chk_employees_status
                               CHECK (
                                   employment_status IN (
                                                         'ACTIVE',
                                                         'INACTIVE',
                                                         'ON_LEAVE'
                                       )
                                   ),

                           CONSTRAINT chk_employees_number_not_blank
                               CHECK (LENGTH(TRIM(employee_number)) > 0),

                           CONSTRAINT chk_employees_not_self_manager
                               CHECK (
                                   manager_employee_id IS NULL
                                       OR manager_employee_id <> id
                                   )
);

-- Indexes

CREATE INDEX idx_employees_tenant
    ON employees(tenant_id);

CREATE INDEX idx_employees_membership
    ON employees(membership_id);

CREATE INDEX idx_employees_manager
    ON employees(tenant_id, manager_employee_id);

CREATE INDEX idx_employees_department
    ON employees(tenant_id, department);

CREATE INDEX idx_employees_status
    ON employees(tenant_id, employment_status);