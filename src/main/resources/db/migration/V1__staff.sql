CREATE TABLE backoffice.staff (
    id uuid PRIMARY KEY DEFAULT uuidv7(),
    username varchar(100) NOT NULL,
    email varchar(255) NOT NULL,
    full_name varchar(255) NOT NULL,
    role varchar(16) NOT NULL CHECK (role IN ('ADMIN', 'MANAGER')),
    status varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'BLOCKED', 'DISABLED')),
    password_hash varchar(512) NOT NULL,
    must_change_password boolean NOT NULL DEFAULT true,
    password_changed_at timestamptz NOT NULL,
    security_version bigint NOT NULL DEFAULT 0 CHECK (security_version >= 0),
    mfa_secret_encrypted bytea,
    mfa_enrolled_at timestamptz,
    last_totp_step bigint NOT NULL DEFAULT -1,
    failed_login_attempts int NOT NULL DEFAULT 0 CHECK (failed_login_attempts >= 0),
    locked_until timestamptz,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by uuid REFERENCES backoffice.staff(id),
    version bigint NOT NULL DEFAULT 0,
    CHECK (created_at <= updated_at),
    CHECK ((mfa_secret_encrypted IS NULL) = (mfa_enrolled_at IS NULL)),
    UNIQUE (username),
    UNIQUE (email)
);
CREATE INDEX staff_status_idx ON backoffice.staff(status);
CREATE INDEX staff_role_idx ON backoffice.staff(role);
