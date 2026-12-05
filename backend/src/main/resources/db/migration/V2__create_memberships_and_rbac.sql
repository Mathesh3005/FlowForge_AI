-- V2: Tenant Memberships and Role-Based Access Control

-- 1. Tenant Memberships
CREATE TABLE tenant_memberships (
                                    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                                    tenant_id UUID NOT NULL,
                                    user_id UUID NOT NULL,

                                    membership_status VARCHAR(20) NOT NULL DEFAULT 'INVITED',
                                    joined_at TIMESTAMPTZ,

                                    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                    CONSTRAINT fk_memberships_tenant
                                        FOREIGN KEY (tenant_id)
                                            REFERENCES tenants(id)
                                            ON DELETE RESTRICT,

                                    CONSTRAINT fk_memberships_user
                                        FOREIGN KEY (user_id)
                                            REFERENCES users(id)
                                            ON DELETE RESTRICT,

                                    CONSTRAINT uq_memberships_tenant_user
                                        UNIQUE (tenant_id, user_id),

                                    CONSTRAINT uq_memberships_tenant_id
                                        UNIQUE (tenant_id, id),

                                    CONSTRAINT chk_membership_status
                                        CHECK (
                                            membership_status IN (
                                                                  'INVITED',
                                                                  'ACTIVE',
                                                                  'SUSPENDED',
                                                                  'REMOVED'
                                                )
                                            )
);

CREATE INDEX idx_memberships_user
    ON tenant_memberships(user_id);

CREATE INDEX idx_memberships_tenant_status
    ON tenant_memberships(tenant_id, membership_status);


-- 2. Roles
CREATE TABLE roles (
                       id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                       tenant_id UUID,

                       code VARCHAR(80) NOT NULL,
                       name VARCHAR(120) NOT NULL,

                       created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                       CONSTRAINT fk_roles_tenant
                           FOREIGN KEY (tenant_id)
                               REFERENCES tenants(id)
                               ON DELETE RESTRICT,

                       CONSTRAINT uq_roles_tenant_id
                           UNIQUE (tenant_id, id),

                       CONSTRAINT chk_roles_code_not_blank
                           CHECK (LENGTH(TRIM(code)) > 0),

                       CONSTRAINT chk_roles_name_not_blank
                           CHECK (LENGTH(TRIM(name)) > 0)
);

-- Tenant-specific roles must have unique codes per tenant.
CREATE UNIQUE INDEX uq_roles_tenant_code
    ON roles(tenant_id, code)
    WHERE tenant_id IS NOT NULL;

-- Global platform roles must have globally unique codes.
CREATE UNIQUE INDEX uq_roles_global_code
    ON roles(code)
    WHERE tenant_id IS NULL;


-- 3. Permissions
CREATE TABLE permissions (
                             id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                             code VARCHAR(120) NOT NULL,
                             description VARCHAR(255),

                             CONSTRAINT uq_permissions_code
                                 UNIQUE (code),

                             CONSTRAINT chk_permissions_code_not_blank
                                 CHECK (LENGTH(TRIM(code)) > 0)
);


-- 4. Membership Roles
CREATE TABLE membership_roles (
                                  tenant_id UUID NOT NULL,
                                  membership_id UUID NOT NULL,
                                  role_id UUID NOT NULL,

                                  assigned_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                  assigned_by_membership_id UUID,

                                  CONSTRAINT pk_membership_roles
                                      PRIMARY KEY (membership_id, role_id),

                                  CONSTRAINT fk_membership_roles_membership
                                      FOREIGN KEY (tenant_id, membership_id)
                                          REFERENCES tenant_memberships(tenant_id, id)
                                          ON DELETE RESTRICT,

                                  CONSTRAINT fk_membership_roles_role
                                      FOREIGN KEY (tenant_id, role_id)
                                          REFERENCES roles(tenant_id, id)
                                          ON DELETE RESTRICT,

                                  CONSTRAINT fk_membership_roles_assigned_by
                                      FOREIGN KEY (tenant_id, assigned_by_membership_id)
                                          REFERENCES tenant_memberships(tenant_id, id)
                                          ON DELETE RESTRICT
);

CREATE INDEX idx_membership_roles_role
    ON membership_roles(tenant_id, role_id);


-- 5. Role Permissions
CREATE TABLE role_permissions (
                                  role_id UUID NOT NULL,
                                  permission_id UUID NOT NULL,

                                  CONSTRAINT pk_role_permissions
                                      PRIMARY KEY (role_id, permission_id),

                                  CONSTRAINT fk_role_permissions_role
                                      FOREIGN KEY (role_id)
                                          REFERENCES roles(id)
                                          ON DELETE RESTRICT,

                                  CONSTRAINT fk_role_permissions_permission
                                      FOREIGN KEY (permission_id)
                                          REFERENCES permissions(id)
                                          ON DELETE RESTRICT
);

CREATE INDEX idx_role_permissions_permission
    ON role_permissions(permission_id);