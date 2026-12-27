INSERT INTO backoffice.permissions (code, audience, description, created_at) VALUES
    ('reports.activity.read', 'obs-backoffice-api', 'Перегляд та експорт звітів про активність у дозволених межах', now())
ON CONFLICT (code) DO NOTHING;
