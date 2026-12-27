INSERT INTO backoffice.permissions (code, audience, description, created_at) VALUES
    ('corporate.roles.read', 'obs-backoffice-api', 'Перегляд корпоративних ролей та каталогу прав', now()),
    ('corporate.roles.manage', 'obs-backoffice-api', 'Керування корпоративними ролями та їх правами', now()),
    ('cards.read', 'obs-backoffice-api', 'Перегляд карток та станів банківських команд', now()),
    ('cards.manage', 'obs-backoffice-api', 'Замовлення та керування картками', now()),
    ('payroll.read', 'obs-backoffice-api', 'Перегляд зарплатних проєктів, працівників, розрахунків та платежів', now()),
    ('payroll.manage', 'obs-backoffice-api', 'Керування зарплатними проєктами та створення зарплатних платежів', now()),
    ('onboarding.read', 'obs-backoffice-api', 'Перегляд onboarding та міграцій компаній', now()),
    ('onboarding.manage', 'obs-backoffice-api', 'Початок та відновлення onboarding і міграцій компаній', now()),
    ('fraud.read', 'obs-backoffice-api', 'Перегляд блокувань та перевірок антифроду', now()),
    ('fraud.manage', 'obs-backoffice-api', 'Рішення служби безпеки щодо антифроду', now())
ON CONFLICT (code) DO NOTHING;
