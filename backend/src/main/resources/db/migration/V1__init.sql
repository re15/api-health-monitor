CREATE TABLE users (
    id            BIGSERIAL PRIMARY KEY,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name  VARCHAR(100) NOT NULL,
    status_slug   VARCHAR(80)  NOT NULL UNIQUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE monitors (
    id                   BIGSERIAL PRIMARY KEY,
    owner_id             BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name                 VARCHAR(100) NOT NULL,
    url                  VARCHAR(2048) NOT NULL,
    http_method          VARCHAR(10)  NOT NULL DEFAULT 'GET',
    expected_status      INT,
    keyword              VARCHAR(200),
    interval_seconds     INT          NOT NULL CHECK (interval_seconds >= 10),
    timeout_ms           INT          NOT NULL CHECK (timeout_ms BETWEEN 500 AND 30000),
    failure_threshold    INT          NOT NULL DEFAULT 2 CHECK (failure_threshold BETWEEN 1 AND 10),
    enabled              BOOLEAN      NOT NULL DEFAULT TRUE,
    public_visible       BOOLEAN      NOT NULL DEFAULT TRUE,
    alert_email          VARCHAR(255),
    webhook_url          VARCHAR(2048),
    status               VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    consecutive_failures INT          NOT NULL DEFAULT 0,
    last_checked_at      TIMESTAMPTZ,
    last_latency_ms      INT,
    last_error           VARCHAR(500),
    next_check_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    ssl_expires_at       TIMESTAMPTZ,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_monitors_owner ON monitors (owner_id);
CREATE INDEX idx_monitors_due ON monitors (next_check_at) WHERE enabled;

CREATE TABLE check_results (
    id          BIGSERIAL PRIMARY KEY,
    monitor_id  BIGINT      NOT NULL REFERENCES monitors (id) ON DELETE CASCADE,
    checked_at  TIMESTAMPTZ NOT NULL,
    success     BOOLEAN     NOT NULL,
    status_code INT,
    latency_ms  INT,
    error       VARCHAR(500)
);
CREATE INDEX idx_checks_monitor_time ON check_results (monitor_id, checked_at DESC);
CREATE INDEX idx_checks_time ON check_results (checked_at);

CREATE TABLE incidents (
    id            BIGSERIAL PRIMARY KEY,
    monitor_id    BIGINT       NOT NULL REFERENCES monitors (id) ON DELETE CASCADE,
    started_at    TIMESTAMPTZ  NOT NULL,
    resolved_at   TIMESTAMPTZ,
    cause         VARCHAR(500) NOT NULL,
    failed_checks INT          NOT NULL DEFAULT 1
);
CREATE INDEX idx_incidents_monitor ON incidents (monitor_id, started_at DESC);
-- At most one open incident per monitor.
CREATE UNIQUE INDEX uq_incidents_open ON incidents (monitor_id) WHERE resolved_at IS NULL;
