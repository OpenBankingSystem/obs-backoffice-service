INSERT INTO backoffice.permissions (code, audience, description, created_at) VALUES
    ('acquiring.read', 'obs-backoffice-api', 'Перегляд заявок на еквайринг і магазинів компаній', now())
ON CONFLICT (code) DO NOTHING;
