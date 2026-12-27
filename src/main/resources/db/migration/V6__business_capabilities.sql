INSERT INTO backoffice.permissions (code, audience, description, created_at) VALUES
    ('corporate.clients.read', 'obs-backoffice-api', 'Перегляд компаній клієнтів банку', now()),
    ('corporate.clients.manage', 'obs-backoffice-api', 'Створення і зміна компаній клієнтів банку', now()),
    ('customers.users.read', 'obs-backoffice-api', 'Перегляд клієнтських користувачів', now()),
    ('customers.users.manage', 'obs-backoffice-api', 'Керування клієнтськими користувачами і блокуванням', now()),
    ('corporate.memberships.read', 'obs-backoffice-api', 'Перегляд корпоративних прав користувачів', now()),
    ('corporate.memberships.manage', 'obs-backoffice-api', 'Керування корпоративними правами користувачів', now()),
    ('account.limits.read', 'obs-backoffice-api', 'Перегляд рахунків, правил доступу і платіжних лімітів', now()),
    ('account.limits.manage', 'obs-backoffice-api', 'Зміна правил доступу до рахунків і платіжних лімітів', now()),
    ('payments.read', 'obs-backoffice-api', 'Перегляд платежів і історії їх станів', now());
