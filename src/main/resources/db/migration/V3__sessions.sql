CREATE TABLE backoffice.login_attempts (
    id uuid PRIMARY KEY DEFAULT uuidv7(),
    staff_id uuid NOT NULL REFERENCES backoffice.staff(id),
    state varchar(32) NOT NULL CHECK (state IN ('PENDING_MFA', 'PENDING_MFA_ENROLLMENT', 'COMPLETED', 'EXPIRED')),
    attempt_digest bytea NOT NULL UNIQUE CHECK (octet_length(attempt_digest) = 32),
    pending_mfa_secret_encrypted bytea,
    expires_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    version bigint NOT NULL DEFAULT 0
);
CREATE INDEX login_attempts_expiry_idx ON backoffice.login_attempts(expires_at);

CREATE TABLE backoffice.sessions (
    id uuid PRIMARY KEY DEFAULT uuidv7(),
    staff_id uuid NOT NULL REFERENCES backoffice.staff(id),
    status varchar(16) NOT NULL CHECK (status IN ('ACTIVE', 'REVOKED')),
    security_version bigint NOT NULL,
    authenticated_at timestamptz NOT NULL,
    mfa_verified_at timestamptz,
    idle_expires_at timestamptz NOT NULL,
    absolute_expires_at timestamptz NOT NULL,
    revoked_at timestamptz,
    ip_address varchar(64),
    user_agent varchar(512),
    version bigint NOT NULL DEFAULT 0,
    CHECK (idle_expires_at <= absolute_expires_at),
    CHECK (authenticated_at < absolute_expires_at),
    CHECK ((status = 'ACTIVE' AND revoked_at IS NULL) OR (status = 'REVOKED' AND revoked_at IS NOT NULL))
);
CREATE INDEX sessions_staff_idx ON backoffice.sessions(staff_id);

CREATE TABLE backoffice.refresh_tokens (
    id uuid PRIMARY KEY DEFAULT uuidv7(),
    session_id uuid NOT NULL REFERENCES backoffice.sessions(id),
    family_id uuid NOT NULL,
    digest bytea NOT NULL UNIQUE CHECK (octet_length(digest) = 32),
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz,
    revoked_at timestamptz,
    successor_id uuid REFERENCES backoffice.refresh_tokens(id),
    created_at timestamptz NOT NULL
);
CREATE INDEX refresh_tokens_session_idx ON backoffice.refresh_tokens(session_id);
CREATE INDEX refresh_tokens_family_idx ON backoffice.refresh_tokens(family_id);
