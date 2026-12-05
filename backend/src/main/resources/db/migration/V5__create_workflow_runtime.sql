-- V5: Create Workflow Runtime
-- Workflow Instances, Step Executions and Step Attempts

-- =====================================================
-- 1. WORKFLOW INSTANCES
-- =====================================================

CREATE TABLE workflow_instances (
                                    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                                    tenant_id UUID NOT NULL,
                                    workflow_definition_id UUID NOT NULL,
                                    workflow_version_id UUID NOT NULL,
                                    requested_by_membership_id UUID NOT NULL,

                                    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',

                                    input_data JSONB NOT NULL,
                                    output_data JSONB,

                                    idempotency_key VARCHAR(160),
                                    correlation_id UUID NOT NULL DEFAULT gen_random_uuid(),

                                    started_at TIMESTAMPTZ,
                                    completed_at TIMESTAMPTZ,

                                    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                    version BIGINT NOT NULL DEFAULT 0,

                                    CONSTRAINT fk_workflow_instances_version
                                        FOREIGN KEY (
                                                     tenant_id,
                                                     workflow_definition_id,
                                                     workflow_version_id
                                            )
                                            REFERENCES workflow_versions (
                                                                          tenant_id,
                                                                          workflow_definition_id,
                                                                          id
                                                )
                                            ON DELETE RESTRICT,

                                    CONSTRAINT fk_workflow_instances_requester
                                        FOREIGN KEY (tenant_id, requested_by_membership_id)
                                            REFERENCES tenant_memberships(tenant_id, id)
                                            ON DELETE RESTRICT,

                                    CONSTRAINT uq_workflow_instances_tenant_id
                                        UNIQUE (tenant_id, id),

    -- Supports version-safe step execution references.
                                    CONSTRAINT uq_workflow_instances_tenant_version
                                        UNIQUE (tenant_id, id, workflow_version_id),

                                    CONSTRAINT chk_workflow_instances_status
                                        CHECK (
                                            status IN (
                                                       'PENDING',
                                                       'RUNNING',
                                                       'WAITING_FOR_APPROVAL',
                                                       'COMPLETED',
                                                       'FAILED',
                                                       'CANCELLED'
                                                )
                                            ),

                                    CONSTRAINT chk_workflow_instances_version
                                        CHECK (version >= 0),

                                    CONSTRAINT chk_workflow_instances_timestamps
                                        CHECK (
                                            completed_at IS NULL
                                                OR started_at IS NOT NULL
                                            )
);

-- Idempotency: prevent duplicate workflow submissions.
CREATE UNIQUE INDEX uq_workflow_instances_idempotency
    ON workflow_instances (
                           tenant_id,
                           requested_by_membership_id,
                           idempotency_key
        )
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX idx_workflow_instances_status
    ON workflow_instances(
                          tenant_id,
                          status,
                          created_at DESC
        );

CREATE INDEX idx_workflow_instances_requester
    ON workflow_instances(
                          tenant_id,
                          requested_by_membership_id,
                          created_at DESC
        );

CREATE INDEX idx_workflow_instances_version
    ON workflow_instances(tenant_id, workflow_version_id);


-- =====================================================
-- 2. STEP EXECUTIONS
-- =====================================================

CREATE TABLE step_executions (
                                 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                                 tenant_id UUID NOT NULL,
                                 workflow_instance_id UUID NOT NULL,
                                 workflow_version_id UUID NOT NULL,
                                 workflow_step_id UUID NOT NULL,

                                 status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

                                 input_data JSONB,
                                 output_data JSONB,

                                 attempt_count INTEGER NOT NULL DEFAULT 0,

                                 available_at TIMESTAMPTZ,
                                 claimed_at TIMESTAMPTZ,
                                 lease_expires_at TIMESTAMPTZ,

                                 started_at TIMESTAMPTZ,
                                 finished_at TIMESTAMPTZ,

                                 error_code VARCHAR(100),
                                 error_message TEXT,

                                 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                 updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                 version BIGINT NOT NULL DEFAULT 0,

    -- Instance and workflow version must match.
                                 CONSTRAINT fk_step_executions_instance
                                     FOREIGN KEY (
                                                  tenant_id,
                                                  workflow_instance_id,
                                                  workflow_version_id
                                         )
                                         REFERENCES workflow_instances (
                                                                        tenant_id,
                                                                        id,
                                                                        workflow_version_id
                                             )
                                         ON DELETE RESTRICT,

    -- Step must belong to the same tenant and version.
                                 CONSTRAINT fk_step_executions_step
                                     FOREIGN KEY (
                                                  tenant_id,
                                                  workflow_version_id,
                                                  workflow_step_id
                                         )
                                         REFERENCES workflow_steps (
                                                                    tenant_id,
                                                                    workflow_version_id,
                                                                    id
                                             )
                                         ON DELETE RESTRICT,

                                 CONSTRAINT uq_step_executions_instance_step
                                     UNIQUE (workflow_instance_id, workflow_step_id),

                                 CONSTRAINT uq_step_executions_tenant_id
                                     UNIQUE (tenant_id, id),

                                 CONSTRAINT chk_step_executions_status
                                     CHECK (
                                         status IN (
                                                    'PENDING',
                                                    'READY',
                                                    'RUNNING',
                                                    'WAITING',
                                                    'SUCCEEDED',
                                                    'FAILED',
                                                    'SKIPPED',
                                                    'CANCELLED'
                                             )
                                         ),

                                 CONSTRAINT chk_step_executions_attempt_count
                                     CHECK (attempt_count >= 0),

                                 CONSTRAINT chk_step_executions_version
                                     CHECK (version >= 0),

                                 CONSTRAINT chk_step_executions_lease
                                     CHECK (
                                         lease_expires_at IS NULL
                                             OR claimed_at IS NOT NULL
                                         ),

                                 CONSTRAINT chk_step_executions_timestamps
                                     CHECK (
                                         finished_at IS NULL
                                             OR started_at IS NOT NULL
                                         )
);

CREATE INDEX idx_step_executions_instance
    ON step_executions(
                       tenant_id,
                       workflow_instance_id,
                       status
        );

-- Used by the execution scheduler to find ready work.
CREATE INDEX idx_step_executions_available
    ON step_executions(available_at)
    WHERE status IN ('READY', 'PENDING');

CREATE INDEX idx_step_executions_expired_leases
    ON step_executions(lease_expires_at)
    WHERE status = 'RUNNING';


-- =====================================================
-- 3. STEP ATTEMPTS
-- =====================================================

CREATE TABLE step_attempts (
                               id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                               tenant_id UUID NOT NULL,
                               step_execution_id UUID NOT NULL,

                               attempt_number INTEGER NOT NULL,

                               status VARCHAR(20) NOT NULL DEFAULT 'RUNNING',

                               started_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                               finished_at TIMESTAMPTZ,

                               error_code VARCHAR(100),
                               error_details JSONB,
                               result_summary JSONB,

                               created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                               CONSTRAINT fk_step_attempts_execution
                                   FOREIGN KEY (tenant_id, step_execution_id)
                                       REFERENCES step_executions(tenant_id, id)
                                       ON DELETE RESTRICT,

                               CONSTRAINT uq_step_attempts_number
                                   UNIQUE (step_execution_id, attempt_number),

                               CONSTRAINT chk_step_attempts_number
                                   CHECK (attempt_number > 0),

                               CONSTRAINT chk_step_attempts_status
                                   CHECK (
                                       status IN (
                                                  'RUNNING',
                                                  'SUCCEEDED',
                                                  'FAILED',
                                                  'TIMED_OUT'
                                           )
                                       ),

                               CONSTRAINT chk_step_attempts_timestamps
                                   CHECK (
                                       finished_at IS NULL
                                           OR finished_at >= started_at
                                       ),

                               CONSTRAINT chk_step_attempts_error_details
                                   CHECK (
                                       error_details IS NULL
                                           OR jsonb_typeof(error_details) = 'object'
                                       ),

                               CONSTRAINT chk_step_attempts_result_summary
                                   CHECK (
                                       result_summary IS NULL
                                           OR jsonb_typeof(result_summary) = 'object'
                                       )
);

CREATE INDEX idx_step_attempts_execution
    ON step_attempts(step_execution_id, attempt_number);