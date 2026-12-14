-- V1__init.sql
-- Auth service schema: tenants, users, per-service provisioning state and the transactional outbox.

CREATE TABLE tenants (
    id VARCHAR(255) PRIMARY KEY,
    company_name VARCHAR(255) NOT NULL UNIQUE,
    company_code VARCHAR(255) NOT NULL UNIQUE,
    status VARCHAR(50) NOT NULL,
    provisioning_id VARCHAR(255),
    create_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    admin_username VARCHAR(255) NOT NULL,
    admin_email VARCHAR(255) NOT NULL,
    admin_password VARCHAR(255) NOT NULL,
    admin_first_name VARCHAR(255) NOT NULL,
    admin_last_name VARCHAR(255) NOT NULL
);

CREATE TABLE users (
    id VARCHAR(255) PRIMARY KEY,
    username VARCHAR(255) NOT NULL,
    password VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    first_name VARCHAR(255) NOT NULL,
    last_name VARCHAR(255),
    role VARCHAR(255) NOT NULL,
    tenant_id VARCHAR(255),
    create_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_user_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id)
);

CREATE TABLE provision (
    id VARCHAR(255) PRIMARY KEY,
    tenant_id VARCHAR(255) NOT NULL,
    service_type VARCHAR(50) NOT NULL,
    state VARCHAR(50) NOT NULL,
    provisioning_id VARCHAR(255) NOT NULL,
    failure_reason VARCHAR(1000),
    create_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_provision_tenant_service UNIQUE (tenant_id, service_type),
    CONSTRAINT fk_provision_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id) ON DELETE CASCADE
);

CREATE INDEX idx_provision_state_updated_at ON provision (state, updated_at);

CREATE TABLE outbox_events (
    id VARCHAR(255) PRIMARY KEY,
    seq_no BIGINT GENERATED ALWAYS AS IDENTITY,
    aggregate_type VARCHAR(255) NOT NULL,
    aggregate_id VARCHAR(255) NOT NULL,
    event_type VARCHAR(255) NOT NULL,
    topic VARCHAR(255) NOT NULL,
    message_key VARCHAR(255) NOT NULL,
    payload TEXT NOT NULL,
    published_at TIMESTAMP,
    attempts INTEGER NOT NULL DEFAULT 0,
    last_error VARCHAR(1000),
    create_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

-- Partial index: the relay only ever scans unpublished rows.
CREATE INDEX idx_outbox_unpublished ON outbox_events (seq_no) WHERE published_at IS NULL;
CREATE INDEX idx_outbox_published_at ON outbox_events (published_at) WHERE published_at IS NOT NULL;
