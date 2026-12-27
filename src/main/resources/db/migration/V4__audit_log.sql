CREATE TABLE backoffice.audit_log (
    event_id uuid PRIMARY KEY DEFAULT uuidv7(),
    actor varchar(512) NOT NULL,
    subject_staff_id uuid REFERENCES backoffice.staff(id),
    action varchar(64) NOT NULL,
    result varchar(32) NOT NULL,
    detail varchar(1000),
    occurred_at timestamptz NOT NULL
);
CREATE INDEX audit_log_subject_time_idx ON backoffice.audit_log(subject_staff_id, occurred_at);
CREATE INDEX audit_log_action_time_idx ON backoffice.audit_log(action, occurred_at);
