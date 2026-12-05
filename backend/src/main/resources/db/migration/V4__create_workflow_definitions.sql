-- V4: Create Workflow Definitions, Versions, Steps and Transitions

-- =====================================================
-- 1. WORKFLOW DEFINITIONS
-- =====================================================

CREATE TABLE workflow_definitions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    tenant_id UUID NOT NULL,

    name VARCHAR(180) NOT NULL,
    description TEXT,

    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',

    current_published_version_id UUID,

    created_by_membership_id UUID NOT NULL,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_workflow_definitions_tenant
        FOREIGN KEY (tenant_id)
        REFERENCES tenants(id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_workflow_definitions_creator
        FOREIGN KEY (tenant_id, created_by_membership_id)
        REFERENCES tenant_memberships(tenant_id, id)
        ON DELETE RESTRICT,

    CONSTRAINT uq_workflow_definitions_tenant_id
        UNIQUE (tenant_id, id),

    CONSTRAINT chk_workflow_definitions_status
        CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),

    CONSTRAINT chk_workflow_definitions_name
        CHECK (LENGTH(TRIM(name)) > 0)
);

CREATE INDEX idx_workflow_definitions_tenant
    ON workflow_definitions(tenant_id);

CREATE INDEX idx_workflow_definitions_status
    ON workflow_definitions(tenant_id, status);


-- =====================================================
-- 2. WORKFLOW VERSIONS
-- =====================================================

CREATE TABLE workflow_versions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    tenant_id UUID NOT NULL,
    workflow_definition_id UUID NOT NULL,

    version_number INTEGER NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',

    trigger_type VARCHAR(40) NOT NULL,

    input_schema JSONB NOT NULL,
    definition_metadata JSONB NOT NULL DEFAULT '{}'::jsonb,

    created_by_membership_id UUID NOT NULL,
    published_by_membership_id UUID,

    published_at TIMESTAMPTZ,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_workflow_versions_definition
        FOREIGN KEY (tenant_id, workflow_definition_id)
        REFERENCES workflow_definitions(tenant_id, id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_workflow_versions_creator
        FOREIGN KEY (tenant_id, created_by_membership_id)
        REFERENCES tenant_memberships(tenant_id, id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_workflow_versions_publisher
        FOREIGN KEY (tenant_id, published_by_membership_id)
        REFERENCES tenant_memberships(tenant_id, id)
        ON DELETE RESTRICT,

    CONSTRAINT uq_workflow_versions_definition_version
        UNIQUE (workflow_definition_id, version_number),

    CONSTRAINT uq_workflow_versions_tenant_id
        UNIQUE (tenant_id, id),

    -- Supports definition-specific published-version reference.
    CONSTRAINT uq_workflow_versions_tenant_definition_id
        UNIQUE (tenant_id, workflow_definition_id, id),

    CONSTRAINT chk_workflow_versions_number
        CHECK (version_number > 0),

    CONSTRAINT chk_workflow_versions_status
        CHECK (status IN ('DRAFT', 'PUBLISHED', 'RETIRED')),

    CONSTRAINT chk_workflow_versions_publication
        CHECK (
            (status <> 'PUBLISHED')
            OR (
                published_at IS NOT NULL
                AND published_by_membership_id IS NOT NULL
            )
        )
);

CREATE INDEX idx_workflow_versions_definition
    ON workflow_versions(tenant_id, workflow_definition_id);

CREATE INDEX idx_workflow_versions_status
    ON workflow_versions(tenant_id, status);


-- =====================================================
-- 3. CURRENT PUBLISHED VERSION REFERENCE
-- =====================================================

ALTER TABLE workflow_definitions
ADD CONSTRAINT fk_workflow_definitions_current_version
FOREIGN KEY (
    tenant_id,
    id,
    current_published_version_id
)
REFERENCES workflow_versions (
    tenant_id,
    workflow_definition_id,
    id
)
ON DELETE RESTRICT;


-- =====================================================
-- 4. WORKFLOW STEPS
-- =====================================================

CREATE TABLE workflow_steps (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    tenant_id UUID NOT NULL,
    workflow_version_id UUID NOT NULL,

    step_key VARCHAR(100) NOT NULL,
    name VARCHAR(160) NOT NULL,

    step_type VARCHAR(30) NOT NULL,

    configuration JSONB NOT NULL,

    position_x NUMERIC(10,2),
    position_y NUMERIC(10,2),

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_workflow_steps_version
        FOREIGN KEY (tenant_id, workflow_version_id)
        REFERENCES workflow_versions(tenant_id, id)
        ON DELETE RESTRICT,

    CONSTRAINT uq_workflow_steps_version_key
        UNIQUE (workflow_version_id, step_key),

    CONSTRAINT uq_workflow_steps_tenant_id
        UNIQUE (tenant_id, id),

    -- Supports tenant and version-safe transition references.
    CONSTRAINT uq_workflow_steps_tenant_version_id
        UNIQUE (tenant_id, workflow_version_id, id),

    CONSTRAINT chk_workflow_steps_type
        CHECK (
            step_type IN (
                'START',
                'TASK',
                'CONDITION',
                'APPROVAL',
                'END'
            )
        ),

    CONSTRAINT chk_workflow_steps_key
        CHECK (LENGTH(TRIM(step_key)) > 0),

    CONSTRAINT chk_workflow_steps_name
        CHECK (LENGTH(TRIM(name)) > 0),

    CONSTRAINT chk_workflow_steps_configuration
        CHECK (jsonb_typeof(configuration) = 'object')
);

CREATE INDEX idx_workflow_steps_version
    ON workflow_steps(tenant_id, workflow_version_id);

CREATE INDEX idx_workflow_steps_type
    ON workflow_steps(tenant_id, workflow_version_id, step_type);


-- =====================================================
-- 5. WORKFLOW TRANSITIONS
-- =====================================================

CREATE TABLE workflow_transitions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    tenant_id UUID NOT NULL,
    workflow_version_id UUID NOT NULL,

    source_step_id UUID NOT NULL,
    target_step_id UUID NOT NULL,

    condition_expression JSONB,

    priority INTEGER NOT NULL DEFAULT 0,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_workflow_transitions_source
        FOREIGN KEY (
            tenant_id,
            workflow_version_id,
            source_step_id
        )
        REFERENCES workflow_steps(
            tenant_id,
            workflow_version_id,
            id
        )
        ON DELETE RESTRICT,

    CONSTRAINT fk_workflow_transitions_target
        FOREIGN KEY (
            tenant_id,
            workflow_version_id,
            target_step_id
        )
        REFERENCES workflow_steps(
            tenant_id,
            workflow_version_id,
            id
        )
        ON DELETE RESTRICT,

    CONSTRAINT chk_workflow_transitions_no_self_loop
        CHECK (source_step_id <> target_step_id),

    CONSTRAINT chk_workflow_transitions_condition
        CHECK (
            condition_expression IS NULL
            OR jsonb_typeof(condition_expression) = 'object'
        )
);

-- Prevent duplicate edges with identical routes.
CREATE UNIQUE INDEX uq_workflow_transitions_route
    ON workflow_transitions (
        tenant_id,
        workflow_version_id,
        source_step_id,
        target_step_id,
        (COALESCE(condition_expression, 'null'::jsonb))
    );

CREATE INDEX idx_workflow_transitions_source
    ON workflow_transitions(
        tenant_id,
        workflow_version_id,
        source_step_id
    );

CREATE INDEX idx_workflow_transitions_target
    ON workflow_transitions(
        tenant_id,
        workflow_version_id,
        target_step_id
    );
