# Охоплення сервісів бекофісом

Backoffice є єдиним бізнес-API для автентифікованого працівника. Власники зберігають дані, перевіряють workload і виконують свої доменні правила. Backoffice перевіряє живу MFA-сесію, роль/grants, задає employee-scoped idempotency key і веде аудит зовнішньої операції. Для звітів про активність менеджеру задають перелік дозволених компаній і користувачів. Решта операцій мають глобальні дозволи.

## Реалізовані підключення

Усі бізнес-маршрути нижче починаються з `/api/backoffice/v1`.

| Сервіс | Перегляд | Керування |
| --- | --- | --- |
| Backoffice Auth | `/me`, `/employees`, каталог і grants | Identity, ролі, MFA та сесії працівників через окремий Auth `/api/admin/employees`; grants через бізнес-API |
| Corporate | `/companies`, зведена `/companies/{clientId}/overview` | Створення, реквізити, стан |
| User Profile | `/customer-users`, `/customer-users/{userId}/settings` | Створення профілю, PATCH personal/settings |
| Customer Auth | `/customer-users/{userId}/identity-status` | Provision identity, block/unblock із securityVersion |
| Corporate Access | Членства з відпустками, ролі компанії, `/corporate-permissions` | Членства/overrides, створення та заміна корпоративних ролей |
| Account | Рахунки, company/user account-policy | Платіжні ліміти з expectedRevision |
| Payment | `/payments`, платіж та історія | Поточний owner backoffice контракт дозволяє лише читання |
| Antifraud | Блокування/watchlist, held reviews | SECURITY: блокування, зняття, review resolution, labels |
| Report | [Звіти про активність клієнтських користувачів](business-api.md#звіти-про-активність), JSON і CSV | Доступ менеджера обмежений дозволом і переліком компаній чи користувачів |
| Audit | `/audit/events/search`, `/audit/events/aggregate` | Історія є append-only; UI не редагує факти |
| Onboarding | `/onboarding/{id}`, `/company-migrations/{id}` | Begin, resume, затверджений snapshot міграції |
| Card Management | Картки й стан команд компанії | Випуск, activation/suspend/resume/close/replace, controls, limits, wallet commands |
| Payroll | Проєкти, працівники, time entries, reports, runs, платіжні завдання | Проєкти/працівники/compensation, time entries/reports/batch, calculate/finalize |

Каталог `GET /integrations` перераховує також відсутні бізнес-підключення та інфраструктуру. `INTEGRATED` означає реалізований адаптер. `configured=true` означає задану адресу; endpoint може бути недоступним або відхиляти workload. Health інших сервісів цей маршрут не перевіряє. Зведена картка читає незалежні snapshots із власників; кожен preview обмежений 20 записами. Для повного переліку використовуйте відповідний paginated маршрут, зокрема Payroll `page`/`size`.

## Контракти, потрібні для решти сервісів

Ці сервіси присутні в каталозі як `CONTRACT_REQUIRED`. Адреса сама по собі не дає нового доступу.

| Сервіс | Наявний інтерфейс | Що потрібно для бізнес-інтеграції |
| --- | --- | --- |
| Ticket | Bank REST `/api/bank/v1/tickets`, `/ticket-admin` із JWT UUID subject та scopes `ticket.manager/admin` | Узгодити Bank Auth із непрозорими Backoffice Auth tokens або додати owner mTLS API для працівників; зберегти групові права/призначення |
| Statement | Клієнтські виписки й операції з Auth/Account контекстом | Окремий bank reader API із company/account scope, employee attribution та аудитом доступу |
| Esign | Клієнтське підписання; workload document registration/evidence read | Окремий operator API для статусів запитів/ключів; визначити дозволені operator mutations без підміни підписанта |
| Signature Matrix | Get/Replace для корпоративного користувача | Bank reader/writer контракт, правила зміни підписантів та concurrency/audit |
| Notification | Producer ingress та персональний inbox | Глобальний delivery query/admin контракт; узгодити Bank Auth для inbox працівника |
| Rules | Kafka evaluator `RULES_EVALUATE` із pinned immutable policy version | Визначити окремий каталог/approval/versioning для нового policy release; evaluator не є API редагування |

Realtime, MFA та Messaging — інфраструктурні залежності. MFA клієнта належить Customer Auth; MFA працівника — Backoffice Auth. Realtime потребує окремого сумісного Bank Auth перед персональними з'єднаннями працівника. Messaging — бібліотека Kafka inbox/outbox. Gateway має відокремлені маршрути й audience бекофісу; його конфігурація не редагується бізнес-API.

Payroll supporting documents та card stored-card vault залишаються окремими owner API. Цей бекофіс показує посилання на документи та token UUID у доменних відповідях, але не додає upload/download доказових документів або PAN/CVV/token resolution. Правила зберігання та доступу до таких даних потрібно визначити для окремих операцій.

## Налаштування середовища

1. Запустити Backoffice Auth, власну PostgreSQL бекофісу та потрібні owner сервіси.
2. Задати значення з [.env.example](../.env.example) в середовищі Java. Порожній endpoint повертає `503`; `.env` не читається автоматично.
3. Сертифікат бекофісу має один точний SPIFFE URI. Довірити його CA власникам, включити цей URI до потрібних allowlists у [business-api.md](business-api.md#підключення-власників-даних), зберігши дозволи чинних workload.
4. `BACKOFFICE_SERVICE_TLS_CA` має довіряти CA усіх серверних сертифікатів, а DNS/URL має відповідати їх SAN. HTTPS Cards/Payroll використовують service TLS material; Auth TLS може бути окремим. Приклади сертифікатів із різних репозиторіїв не гарантують спільний CA.
5. Виконати `./scripts/verify.sh`, налаштувати gateway targets, зовнішній HTTPS, IP allowlist і UI origins. Не змішувати localhost ports різних сервісів.

Поточний `obs-dev-stack` не запускає Backoffice та Backoffice Auth. Спільне розгортання й реальний UI не виконувалися. Автоматичні тести тут перевіряють контрольовані owner peers через справжній mTLS, власні PostgreSQL та реальний сусідній Backoffice Auth; вони не доводять доступність production залежностей.
