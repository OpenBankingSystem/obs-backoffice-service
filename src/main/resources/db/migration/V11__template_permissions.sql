INSERT INTO backoffice.permissions (code, audience, description, created_at) VALUES
    ('templates.read', 'obs-backoffice-api', 'Перегляд текстів повідомлень, документів і заявок', now())
ON CONFLICT (code) DO NOTHING;
