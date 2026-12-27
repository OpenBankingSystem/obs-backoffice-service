INSERT INTO backoffice.permissions (code, audience, description, created_at) VALUES
    ('compliance.read', 'obs-backoffice-api', 'Перегляд перевірок на санкції та стану списків', now())
ON CONFLICT (code) DO NOTHING;
