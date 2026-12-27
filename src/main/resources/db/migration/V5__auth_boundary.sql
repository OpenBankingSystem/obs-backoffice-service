-- Preserve legacy identities, grants and audit without trusting their UUIDs as
-- Auth identities. No legacy password, role or permission is activated here.
CREATE SCHEMA backoffice_legacy;
CREATE TABLE backoffice_legacy.permissions (LIKE backoffice.permissions INCLUDING ALL);
INSERT INTO backoffice_legacy.permissions SELECT * FROM backoffice.permissions;
ALTER TABLE backoffice.staff SET SCHEMA backoffice_legacy;
ALTER TABLE backoffice.staff_permissions SET SCHEMA backoffice_legacy;
ALTER TABLE backoffice.login_attempts SET SCHEMA backoffice_legacy;
ALTER TABLE backoffice.sessions SET SCHEMA backoffice_legacy;
ALTER TABLE backoffice.refresh_tokens SET SCHEMA backoffice_legacy;
ALTER TABLE backoffice.audit_log SET SCHEMA backoffice_legacy;
ALTER TABLE backoffice_legacy.staff_permissions DROP CONSTRAINT staff_permissions_permission_code_fkey;
ALTER TABLE backoffice_legacy.staff_permissions ADD CONSTRAINT staff_permissions_permission_code_fkey
    FOREIGN KEY (permission_code) REFERENCES backoffice_legacy.permissions(code);
REVOKE ALL ON SCHEMA backoffice_legacy FROM PUBLIC;
REVOKE ALL ON ALL TABLES IN SCHEMA backoffice_legacy FROM PUBLIC;

CREATE TABLE backoffice.employee_profiles (
    employee_id uuid PRIMARY KEY,
    email varchar(255) NOT NULL,
    display_name varchar(255) NOT NULL,
    role_names varchar(100) NOT NULL,
    active boolean NOT NULL,
    observed_at timestamptz NOT NULL
);
CREATE TABLE backoffice.employee_permissions (
    employee_id uuid NOT NULL REFERENCES backoffice.employee_profiles(employee_id),
    permission_code varchar(100) NOT NULL REFERENCES backoffice.permissions(code),
    granted_at timestamptz NOT NULL,
    granted_by uuid NOT NULL,
    PRIMARY KEY (employee_id, permission_code)
);
CREATE INDEX employee_permissions_code_idx ON backoffice.employee_permissions(permission_code);
CREATE TABLE backoffice.audit_log (
    event_id uuid PRIMARY KEY DEFAULT uuidv7(),
    actor varchar(512) NOT NULL,
    subject_employee_id uuid,
    action varchar(64) NOT NULL,
    result varchar(32) NOT NULL,
    detail varchar(1000),
    occurred_at timestamptz NOT NULL
);
CREATE INDEX audit_log_subject_time_idx ON backoffice.audit_log(subject_employee_id, occurred_at);
CREATE INDEX audit_log_action_time_idx ON backoffice.audit_log(action, occurred_at);
