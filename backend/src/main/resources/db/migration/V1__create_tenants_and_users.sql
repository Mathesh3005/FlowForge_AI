-- =====================================================
-- V1: Create Tenants and Global Users
-- Database: PostgreSQL 18
-- Project: FlowForge AI
-- =====================================================

-- =========================
-- TENANTS
-- =========================

CREATE TABLE tenants (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    name VARCHAR(160) NOT NULL,

    slug VARCHAR(100) NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_tenants_slug UNIQUE (slug),

    CONSTRAINT chk_tenants_status
        CHECK (status IN ('ACTIVE', 'SUSPENDED', 'CLOSED')),

    CONSTRAINT chk_tenants_name_not_blank
        CHECK (LENGTH(TRIM(name)) > 0),

    CONSTRAINT chk_tenants_slug_not_blank
        CHECK (LENGTH(TRIM(slug)) > 0)
);


-- =========================
-- USERS
-- =========================

CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    email VARCHAR(320) NOT NULL,

    password_hash VARCHAR(255),

    display_name VARCHAR(160) NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',

    email_verified_at TIMESTAMPTZ,

    last_login_at TIMESTAMPTZ,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_users_email_lowercase
        CHECK (email = LOWER(email)),

    CONSTRAINT chk_users_email_not_blank
        CHECK (LENGTH(TRIM(email)) > 0),

    CONSTRAINT chk_users_display_name_not_blank
        CHECK (LENGTH(TRIM(display_name)) > 0),

    CONSTRAINT chk_users_status
        CHECK (status IN ('ACTIVE', 'LOCKED', 'DISABLED'))
);


-- =========================
-- INDEXES
-- =========================

CREATE UNIQUE INDEX uq_users_email
    ON users (email);