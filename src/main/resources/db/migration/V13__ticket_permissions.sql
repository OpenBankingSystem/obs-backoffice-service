INSERT INTO backoffice.permissions (code, audience, description, created_at) VALUES
    ('tickets.read', 'obs-backoffice-api', 'Перегляд звернень клієнтів і листування з ними', now()),
    ('tickets.manage', 'obs-backoffice-api', 'Відповіді клієнтам, внутрішні нотатки та завершення звернень', now())
ON CONFLICT (code) DO NOTHING;
