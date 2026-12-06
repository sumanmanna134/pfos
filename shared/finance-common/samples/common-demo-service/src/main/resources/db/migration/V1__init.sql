CREATE TABLE IF NOT EXISTS idempotency_record (
    owner_id        VARCHAR(64)  NOT NULL,
    idem_key        VARCHAR(64)  NOT NULL,
    fingerprint     CHAR(64)     NOT NULL,
    response_status SMALLINT     NOT NULL,
    response_body   JSONB        NOT NULL,
    location        TEXT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at      TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (owner_id, idem_key)
);

CREATE INDEX IF NOT EXISTS idx_idempotency_record_expires_at
    ON idempotency_record (expires_at);

CREATE TABLE IF NOT EXISTS demo_widget (
    id           VARCHAR(40)  PRIMARY KEY,
    owner_id     VARCHAR(64)  NOT NULL,
    name         VARCHAR(100) NOT NULL,
    amount_minor BIGINT       NOT NULL,
    currency     CHAR(3)      NOT NULL,
    version      BIGINT       NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
