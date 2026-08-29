-- Baseline schema for the Enterprise Expense Approval System.

CREATE TABLE users (
    id            BIGSERIAL PRIMARY KEY,
    email         VARCHAR(180) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    full_name     VARCHAR(160) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    department    VARCHAR(120) NOT NULL,
    manager_id    BIGINT       REFERENCES users (id),
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT users_role_check CHECK (role IN ('EMPLOYEE', 'MANAGER', 'FINANCE', 'ADMIN'))
);

CREATE INDEX idx_users_manager ON users (manager_id);
CREATE INDEX idx_users_role ON users (role);

CREATE TABLE expense_claims (
    id            BIGSERIAL PRIMARY KEY,
    reference     VARCHAR(40)  NOT NULL UNIQUE,
    employee_id   BIGINT       NOT NULL REFERENCES users (id),
    title         VARCHAR(200) NOT NULL,
    justification VARCHAR(2000),
    status        VARCHAR(30)  NOT NULL,
    total_amount  NUMERIC(12, 2) NOT NULL DEFAULT 0,
    currency      VARCHAR(3)   NOT NULL DEFAULT 'USD',
    submitted_at  TIMESTAMPTZ,
    decided_at    TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    version       BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT claims_status_check CHECK (status IN (
        'DRAFT', 'SUBMITTED', 'MANAGER_APPROVED', 'FINANCE_APPROVED',
        'REIMBURSED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT claims_total_non_negative CHECK (total_amount >= 0)
);

CREATE INDEX idx_claims_employee ON expense_claims (employee_id);
CREATE INDEX idx_claims_status ON expense_claims (status);
CREATE INDEX idx_claims_submitted_at ON expense_claims (submitted_at);

CREATE TABLE expense_items (
    id                BIGSERIAL PRIMARY KEY,
    claim_id          BIGINT       NOT NULL REFERENCES expense_claims (id) ON DELETE CASCADE,
    category          VARCHAR(30)  NOT NULL,
    description       VARCHAR(255) NOT NULL,
    amount            NUMERIC(12, 2) NOT NULL,
    spent_on          DATE         NOT NULL,
    receipt_reference VARCHAR(200),
    CONSTRAINT items_category_check CHECK (category IN (
        'TRAVEL', 'ACCOMMODATION', 'MEALS', 'EQUIPMENT', 'SOFTWARE', 'TRAINING', 'OTHER')),
    CONSTRAINT items_amount_positive CHECK (amount > 0)
);

CREATE INDEX idx_items_claim ON expense_items (claim_id);

CREATE TABLE approval_steps (
    id             BIGSERIAL PRIMARY KEY,
    claim_id       BIGINT      NOT NULL REFERENCES expense_claims (id) ON DELETE CASCADE,
    stage_order    INTEGER     NOT NULL,
    required_role  VARCHAR(20) NOT NULL,
    decision       VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    decided_by_id  BIGINT      REFERENCES users (id),
    decided_at     TIMESTAMPTZ,
    comment        VARCHAR(1000),
    CONSTRAINT steps_role_check CHECK (required_role IN ('EMPLOYEE', 'MANAGER', 'FINANCE', 'ADMIN')),
    CONSTRAINT steps_decision_check CHECK (decision IN ('PENDING', 'APPROVED', 'REJECTED', 'SKIPPED')),
    CONSTRAINT steps_unique_stage UNIQUE (claim_id, stage_order)
);

CREATE INDEX idx_steps_claim ON approval_steps (claim_id);

CREATE TABLE audit_events (
    id          BIGSERIAL PRIMARY KEY,
    claim_id    BIGINT,
    actor_email VARCHAR(180) NOT NULL,
    action      VARCHAR(60)  NOT NULL,
    detail      VARCHAR(1000),
    occurred_at TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_audit_claim ON audit_events (claim_id);
CREATE INDEX idx_audit_occurred_at ON audit_events (occurred_at);
