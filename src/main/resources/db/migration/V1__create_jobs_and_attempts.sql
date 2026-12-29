-- Jobs and their execution attempts. Flyway runs this in the configured default schema.
-- Never edit this file after it has been applied; add a new version instead.

CREATE TABLE jobs (
    id                  UUID         NOT NULL,
    job_type            VARCHAR(64)  NOT NULL,
    payload             JSONB        NOT NULL,
    status              VARCHAR(16)  NOT NULL,
    attempt_count       INTEGER      NOT NULL DEFAULT 0,
    lifetime_attempts   INTEGER      NOT NULL DEFAULT 0,
    max_attempts        INTEGER      NOT NULL,
    next_run_at         TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at        TIMESTAMPTZ,
    idempotency_key     VARCHAR(200),
    request_fingerprint VARCHAR(80),
    last_error          TEXT,
    lease_owner         VARCHAR(100),
    lease_expires_at    TIMESTAMPTZ,
    claim_version       BIGINT       NOT NULL DEFAULT 0,

    CONSTRAINT jobs_pkey PRIMARY KEY (id),
    CONSTRAINT jobs_status_check
        CHECK (status IN ('PENDING', 'PROCESSING', 'RETRY_WAIT', 'COMPLETED', 'DEAD')),
    CONSTRAINT jobs_attempts_check
        CHECK (max_attempts >= 1 AND attempt_count >= 0 AND attempt_count <= max_attempts
               AND lifetime_attempts >= attempt_count),
    CONSTRAINT jobs_claim_version_check CHECK (claim_version >= 0),
    CONSTRAINT jobs_payload_object_check CHECK (jsonb_typeof(payload) = 'object'),
    CONSTRAINT jobs_idempotency_pair_check
        CHECK ((idempotency_key IS NULL) = (request_fingerprint IS NULL)),
    CONSTRAINT jobs_lease_check
        CHECK ((status = 'PROCESSING') = (lease_owner IS NOT NULL)
               AND (status = 'PROCESSING') = (lease_expires_at IS NOT NULL)),
    CONSTRAINT jobs_completed_at_check
        CHECK ((status = 'COMPLETED') = (completed_at IS NOT NULL)),
    CONSTRAINT jobs_last_error_length_check CHECK (char_length(last_error) <= 1000)
);

CREATE UNIQUE INDEX jobs_idempotency_key_uq ON jobs (idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE INDEX jobs_status_next_run_idx ON jobs (status, next_run_at);
CREATE INDEX jobs_status_lease_idx ON jobs (status, lease_expires_at);
CREATE INDEX jobs_created_idx ON jobs (created_at DESC, id DESC);
CREATE INDEX jobs_status_created_idx ON jobs (status, created_at DESC, id DESC);

CREATE TABLE job_attempts (
    id             BIGSERIAL    NOT NULL,
    job_id         UUID         NOT NULL,
    attempt_number INTEGER      NOT NULL,
    claim_version  BIGINT       NOT NULL,
    worker_id      VARCHAR(100),
    started_at     TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at    TIMESTAMPTZ,
    outcome        VARCHAR(16),
    error_message  TEXT,
    duration_ms    BIGINT,

    CONSTRAINT job_attempts_pkey PRIMARY KEY (id),
    CONSTRAINT job_attempts_job_fk FOREIGN KEY (job_id) REFERENCES jobs (id),
    CONSTRAINT job_attempts_number_uq UNIQUE (job_id, attempt_number),
    CONSTRAINT job_attempts_number_check CHECK (attempt_number >= 1),
    CONSTRAINT job_attempts_claim_version_check CHECK (claim_version >= 0),
    CONSTRAINT job_attempts_outcome_check CHECK (outcome IN ('SUCCESS', 'FAILURE', 'ABANDONED')),
    CONSTRAINT job_attempts_finished_check CHECK ((outcome IS NULL) = (finished_at IS NULL)),
    CONSTRAINT job_attempts_duration_check CHECK (duration_ms >= 0)
);

CREATE INDEX job_attempts_started_idx ON job_attempts (started_at);

-- The running service reads and writes rows but cannot delete them or change tables.
GRANT SELECT, INSERT, UPDATE ON jobs, job_attempts TO ${appRole};
GRANT USAGE ON SEQUENCE job_attempts_id_seq TO ${appRole};
