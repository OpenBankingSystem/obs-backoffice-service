-- Changes that decide who controls a company wait here until a second employee approves them.
CREATE TABLE backoffice.change_requests (
    id uuid PRIMARY KEY,
    kind varchar(40) NOT NULL,
    company_id uuid,
    target varchar(100),
    -- The exact request the second employee reviews; it may hold personal data and is erased with the decision.
    payload text,
    payload_digest char(64) NOT NULL,
    idempotency_key varchar(128) NOT NULL UNIQUE,
    state varchar(16) NOT NULL CHECK (state IN ('PENDING', 'EXECUTING', 'EXECUTED', 'FAILED', 'REJECTED', 'EXPIRED')),
    requested_by uuid NOT NULL,
    requested_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    decided_by uuid,
    decided_at timestamptz,
    attempted_at timestamptz,
    outcome_code varchar(64),
    result_reference varchar(100),
    CONSTRAINT change_requests_two_employees CHECK (state NOT IN ('EXECUTING', 'EXECUTED', 'FAILED') OR decided_by <> requested_by),
    CONSTRAINT change_requests_decided CHECK ((state IN ('PENDING', 'EXPIRED')) OR (decided_by IS NOT NULL AND decided_at IS NOT NULL)),
    CONSTRAINT change_requests_payload CHECK ((state IN ('PENDING', 'EXECUTING')) = (payload IS NOT NULL))
);
CREATE INDEX change_requests_open_idx ON backoffice.change_requests (requested_at) WHERE state IN ('PENDING', 'EXECUTING');
CREATE INDEX change_requests_time_idx ON backoffice.change_requests (requested_at DESC, id);
