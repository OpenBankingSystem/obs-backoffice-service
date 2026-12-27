CREATE TABLE backoffice.permissions (
    code varchar(100) PRIMARY KEY CHECK (code ~ '^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$'),
    audience varchar(100) NOT NULL,
    description varchar(500) NOT NULL,
    created_at timestamptz NOT NULL
);

CREATE TABLE backoffice.staff_permissions (
    staff_id uuid NOT NULL REFERENCES backoffice.staff(id),
    permission_code varchar(100) NOT NULL REFERENCES backoffice.permissions(code),
    granted_at timestamptz NOT NULL,
    granted_by uuid REFERENCES backoffice.staff(id),
    PRIMARY KEY (staff_id, permission_code)
);
CREATE INDEX staff_permissions_code_idx ON backoffice.staff_permissions(permission_code);

INSERT INTO backoffice.permissions (code, audience, description, created_at) VALUES
    ('backoffice.admin', 'obs-backoffice-api', 'Керування каталогом дозволів backoffice', now()),
    ('backoffice.staff.manage', 'obs-backoffice-api', 'Керування обліковими записами співробітників і видача дозволів', now()),
    ('backoffice.audit.read', 'obs-backoffice-api', 'Перегляд журналу аудиту backoffice', now()),
    ('ticket.manager', 'obs-ticket-api', 'Робота з чергою звернень у obs-ticket-service', now()),
    ('ticket.admin', 'obs-ticket-api', 'Адміністрування довідників obs-ticket-service', now());
