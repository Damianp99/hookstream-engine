CREATE TABLE webhook_endpoints (
    id           UUID PRIMARY KEY,
    url          VARCHAR(2048) NOT NULL,
    secret       VARCHAR(128)  NOT NULL,
    event_types  VARCHAR(1024) NOT NULL,
    active       BOOLEAN       NOT NULL DEFAULT TRUE,
    description  VARCHAR(255),
    created_at   TIMESTAMPTZ   NOT NULL,
    updated_at   TIMESTAMPTZ   NOT NULL,
    version      BIGINT        NOT NULL DEFAULT 0
);

CREATE TABLE events (
    id              UUID PRIMARY KEY,
    event_type      VARCHAR(128) NOT NULL,
    payload         TEXT         NOT NULL,
    idempotency_key VARCHAR(128),
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_events_idempotency_key UNIQUE (idempotency_key)
);

CREATE TABLE deliveries (
    id               UUID PRIMARY KEY,
    event_id         UUID         NOT NULL REFERENCES events (id),
    endpoint_id      UUID         NOT NULL REFERENCES webhook_endpoints (id),
    status           VARCHAR(32)  NOT NULL,
    attempt_count    INT          NOT NULL DEFAULT 0,
    next_attempt_at  TIMESTAMPTZ,
    last_status_code INT,
    last_error       VARCHAR(1024),
    created_at       TIMESTAMPTZ  NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL,
    version          BIGINT       NOT NULL DEFAULT 0
);

CREATE INDEX idx_deliveries_status_next_attempt ON deliveries (status, next_attempt_at);
CREATE INDEX idx_deliveries_event ON deliveries (event_id);

CREATE TABLE delivery_attempts (
    id             UUID PRIMARY KEY,
    delivery_id    UUID        NOT NULL REFERENCES deliveries (id),
    attempt_number INT         NOT NULL,
    status_code    INT,
    duration_ms    BIGINT      NOT NULL,
    success        BOOLEAN     NOT NULL,
    error          VARCHAR(1024),
    attempted_at   TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_delivery_attempts_delivery ON delivery_attempts (delivery_id);
