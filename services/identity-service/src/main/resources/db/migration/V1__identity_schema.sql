-- Identity Service V1
-- Excecuted as `identity_migrator (onwer of schema)`

CREATE TABLE identity.users (
                                id                   TEXT        PRIMARY KEY,
                                display_name         TEXT,
                                email                TEXT,
                                status               TEXT        NOT NULL DEFAULT 'ACTIVE'
                                    CHECK (status IN ('ACTIVE', 'LOCKED')),
                                is_owner             BOOLEAN     NOT NULL DEFAULT FALSE,
                                sessions_valid_after TIMESTAMPTZ NOT NULL DEFAULT now(),
                                created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
                                version              INTEGER     NOT NULL DEFAULT 0
);

-- Single-owner guarantee enforced by PostgreSQL even under concurrent requests.
CREATE UNIQUE INDEX ux_users_single_owner
    ON identity.users (is_owner)
    WHERE is_owner;

CREATE TABLE identity.external_identity (
                                            id            TEXT        PRIMARY KEY,
                                            user_id       TEXT        NOT NULL REFERENCES identity.users (id),
                                            provider      TEXT        NOT NULL CHECK (provider IN ('google')),
                                            subject       TEXT        NOT NULL,
                                            email_at_link TEXT,
                                            linked_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
                                            CONSTRAINT uq_external_identity_provider_subject UNIQUE (provider, subject),
                                            CONSTRAINT uq_external_identity_user_provider    UNIQUE (user_id, provider)
);

CREATE TABLE identity.bootstrap_token (
                                          id          SMALLINT    PRIMARY KEY DEFAULT 1 CHECK (id = 1),
                                          code_hash   BYTEA       NOT NULL,
                                          created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
                                          expires_at  TIMESTAMPTZ NOT NULL,
                                          consumed_at TIMESTAMPTZ
);

CREATE TABLE identity.local_credential (
                                           user_id         TEXT        PRIMARY KEY REFERENCES identity.users (id),
                                           hash            TEXT        NOT NULL,
                                           failed_attempts INTEGER     NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
                                           locked_until    TIMESTAMPTZ,
                                           changed_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE identity.recovery_code (
                                        id         TEXT        PRIMARY KEY,
                                        user_id    TEXT        NOT NULL REFERENCES identity.users (id),
                                        code_hash  BYTEA       NOT NULL UNIQUE,
                                        batch_id   TEXT        NOT NULL,
                                        created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
                                        used_at    TIMESTAMPTZ
);


CREATE INDEX idx_recovery_code_user_active
    ON identity.recovery_code (user_id)
    WHERE used_at IS NULL;

CREATE TABLE identity.user_preferences (
                                           user_id                    TEXT     PRIMARY KEY REFERENCES identity.users (id),
                                           base_currency              CHAR(3)  NOT NULL DEFAULT 'INR'
                                               CHECK (base_currency ~ '^[A-Z]{3}$'),
                                           locale                     TEXT     NOT NULL DEFAULT 'en-IN',
                                           time_zone                  TEXT     NOT NULL DEFAULT 'Asia/Kolkata',
                                           fy_start_month             SMALLINT NOT NULL DEFAULT 4
                                               CHECK (fy_start_month BETWEEN 1 AND 12),
                                           number_format              TEXT     NOT NULL DEFAULT 'LAKH_CRORE'
                                               CHECK (number_format IN ('LAKH_CRORE', 'MILLION')),
                                           safe_to_spend_buffer_minor BIGINT   NOT NULL DEFAULT 0
                                               CHECK (safe_to_spend_buffer_minor >= 0),
                                           version                    INTEGER  NOT NULL DEFAULT 0
);
CREATE TABLE identity.signing_key (
                                      kid             TEXT        PRIMARY KEY,
                                      alg             TEXT        NOT NULL CHECK (alg = 'ES256'),
                                      public_jwk      JSONB       NOT NULL,
                                      private_key_enc BYTEA       NOT NULL,
                                      kek_id          TEXT        NOT NULL,
                                      status          TEXT        NOT NULL CHECK (status IN ('ACTIVE', 'RETIRING', 'RETIRED')),
                                      created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
                                      activated_at    TIMESTAMPTZ,
                                      retire_after    TIMESTAMPTZ
);
-- At most one ACTIVE signing key at any time (0 active keys prevented at startup/rotation in A-05).
CREATE UNIQUE INDEX ux_signing_key_single_active
    ON identity.signing_key (status)
    WHERE status = 'ACTIVE';

CREATE TABLE identity.security_event (
                                         id              TEXT        PRIMARY KEY,
                                         user_id         TEXT        REFERENCES identity.users (id),
                                         type            TEXT        NOT NULL,
                                         result          TEXT        NOT NULL CHECK (result IN ('SUCCESS', 'FAILURE')),
                                         reason_code     TEXT,
                                         ip_hash         BYTEA,
                                         user_agent_hash BYTEA,
                                         at              TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_security_event_user_at
    ON identity.security_event (user_id, at DESC);

CREATE TABLE identity.audit_log (
                                    id        TEXT        PRIMARY KEY,
                                    entity    TEXT        NOT NULL,
                                    entity_id TEXT        NOT NULL,
                                    action    TEXT        NOT NULL,
                                    diff      JSONB,
                                    actor     TEXT        NOT NULL,
                                    at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_audit_log_entity_at
    ON identity.audit_log (entity, entity_id, at DESC);

-- Append-only enforcement for runtime role: live service can INSERT and SELECT, never edit or delete.
REVOKE UPDATE, DELETE ON identity.security_event, identity.audit_log FROM identity_svc;

