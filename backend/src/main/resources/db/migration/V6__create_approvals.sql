-- =========================================================
-- V6: Approval Engine
-- Creates approval tasks and immutable approval decisions
-- =========================================================


-- =========================================================
-- 1. APPROVAL TASKS
-- =========================================================

CREATE TABLE approval_tasks (
                                id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                                tenant_id UUID NOT NULL,

                                step_execution_id UUID NOT NULL,

                                assigned_to_membership_id UUID,

                                assigned_role_code VARCHAR(80),

                                status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

                                due_at TIMESTAMPTZ,

                                created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                decided_at TIMESTAMPTZ,

    -- One approval task per logical step execution
                                CONSTRAINT uq_approval_tasks_step_execution
                                    UNIQUE (step_execution_id),

    -- Supports tenant-safe composite foreign keys
                                CONSTRAINT uq_approval_tasks_tenant_id
                                    UNIQUE (tenant_id, id),

    -- Step execution must belong to the same tenant
                                CONSTRAINT fk_approval_tasks_step_execution
                                    FOREIGN KEY (tenant_id, step_execution_id)
                                        REFERENCES step_executions (tenant_id, id)
                                        ON DELETE RESTRICT,

    -- Assigned membership must belong to the same tenant
                                CONSTRAINT fk_approval_tasks_assigned_membership
                                    FOREIGN KEY (tenant_id, assigned_to_membership_id)
                                        REFERENCES tenant_memberships (tenant_id, id)
                                        ON DELETE RESTRICT,

    -- Valid approval statuses
                                CONSTRAINT chk_approval_tasks_status
                                    CHECK (
                                        status IN (
                                                   'PENDING',
                                                   'APPROVED',
                                                   'REJECTED',
                                                   'CANCELLED',
                                                   'EXPIRED'
                                            )
                                        ),

    -- At least one assignment strategy is required
                                CONSTRAINT chk_approval_tasks_assignment
                                    CHECK (
                                        assigned_to_membership_id IS NOT NULL
                                            OR assigned_role_code IS NOT NULL
                                        ),

    -- Validate role code when provided
                                CONSTRAINT chk_approval_tasks_role_code
                                    CHECK (
                                        assigned_role_code IS NULL
                                            OR length(trim(assigned_role_code)) > 0
                                        ),

    -- Pending tasks must not have a decision timestamp.
    -- Terminal tasks must have one.
                                CONSTRAINT chk_approval_tasks_decision_timestamp
                                    CHECK (
                                        (status = 'PENDING' AND decided_at IS NULL)
                                            OR
                                        (status <> 'PENDING' AND decided_at IS NOT NULL)
                                        ),

                                CONSTRAINT chk_approval_tasks_due_date
                                    CHECK (
                                        due_at IS NULL
                                            OR due_at > created_at
                                        )
);


-- =========================================================
-- 2. APPROVAL TASK INDEXES
-- =========================================================

-- Tenant approval inbox
CREATE INDEX idx_approval_tasks_tenant_status_created
    ON approval_tasks (
                       tenant_id,
                       status,
                       created_at DESC
        );

-- Approvals assigned to a specific membership
CREATE INDEX idx_approval_tasks_assigned_membership
    ON approval_tasks (
                       tenant_id,
                       assigned_to_membership_id,
                       status
        )
    WHERE assigned_to_membership_id IS NOT NULL;

-- Role-based approval lookup
CREATE INDEX idx_approval_tasks_assigned_role
    ON approval_tasks (
                       tenant_id,
                       assigned_role_code,
                       status
        )
    WHERE assigned_role_code IS NOT NULL;

-- Pending approval deadlines
CREATE INDEX idx_approval_tasks_due_at
    ON approval_tasks (tenant_id, due_at)
    WHERE status = 'PENDING';


-- =========================================================
-- 3. APPROVAL DECISIONS
-- =========================================================

CREATE TABLE approval_decisions (
                                    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                                    tenant_id UUID NOT NULL,

                                    approval_task_id UUID NOT NULL,

                                    decided_by_membership_id UUID NOT NULL,

                                    decision VARCHAR(20) NOT NULL,

                                    comment TEXT,

                                    decided_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    -- One final decision per approval task
                                    CONSTRAINT uq_approval_decisions_task
                                        UNIQUE (tenant_id, approval_task_id),

    -- Supports tenant-safe composite references
                                    CONSTRAINT uq_approval_decisions_tenant_id
                                        UNIQUE (tenant_id, id),

    -- Approval task must belong to the same tenant
                                    CONSTRAINT fk_approval_decisions_task
                                        FOREIGN KEY (tenant_id, approval_task_id)
                                            REFERENCES approval_tasks (tenant_id, id)
                                            ON DELETE RESTRICT,

    -- Decision maker must belong to the same tenant
                                    CONSTRAINT fk_approval_decisions_membership
                                        FOREIGN KEY (tenant_id, decided_by_membership_id)
                                            REFERENCES tenant_memberships (tenant_id, id)
                                            ON DELETE RESTRICT,

    -- Only approved or rejected decisions are valid
                                    CONSTRAINT chk_approval_decisions_decision
                                        CHECK (
                                            decision IN ('APPROVED', 'REJECTED')
                                            ),

    -- Avoid empty comments
                                    CONSTRAINT chk_approval_decisions_comment
                                        CHECK (
                                            comment IS NULL
                                                OR length(trim(comment)) > 0
                                            )
);


-- =========================================================
-- 4. APPROVAL DECISION INDEXES
-- =========================================================

-- Decision history for an approval task
CREATE INDEX idx_approval_decisions_task
    ON approval_decisions (
                           tenant_id,
                           approval_task_id,
                           decided_at DESC
        );

-- Decisions made by a membership
CREATE INDEX idx_approval_decisions_actor
    ON approval_decisions (
                           tenant_id,
                           decided_by_membership_id,
                           decided_at DESC
        );