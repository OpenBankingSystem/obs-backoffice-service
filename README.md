# OBS Backoffice Service

Бізнес-API бекофісу: проєкції профілів працівників, каталог дозволів, персональні дозволи й аудит змін. Java 25, Spring Boot 4.0.11, Spring Data JPA, Spring Security, PostgreSQL 18 і Flyway. Окремий `obs-backoffice-auth` є єдиним джерелом облікових записів, ролей, паролів, MFA та сесій.

Backoffice керує компаніями, клієнтськими користувачами та їх налаштуваннями, корпоративними членствами й ролями, платіжними лімітами, картками, зарплатними проєктами, onboarding і міграціями. Він показує рахунки, платежі та їх історію, антифрод і центральний аудит усіх producers. Дані читаються й змінюються через API власників із mTLS. [Маршрути, права й підключення](docs/business-api.md), [охоплення всіх сервісів та межі інтеграцій](docs/integration-coverage.md).

`GET /api/backoffice/v1/companies/{clientId}/overview` об'єднує картку компанії та доступні працівнику розділи. `GET /api/backoffice/v1/integrations` показує реалізовані інтеграції, налаштовані адреси та сервіси, для яких ще потрібен API працівників. `configured=true` означає конфігурацію адреси, а не перевірений стан сервісу.

## Межа між Auth і бізнес-API

Працівника реєструє `ADMIN` або `SUPER_ADMIN` через `/api/admin/employees` сервісу Auth. Ідентифікатор `employeeId` із Auth також є ключем профілю й дозволів у цьому сервісі. Бізнес-API не створює окремих облікових записів, не видає паролі й не проводить MFA. Ролі `ADMIN`, `MANAGER`, `SUPER_ADMIN`, `REGULATOR`, `SECURITY` завжди надходять із поточної перевірки Auth.

Після email/Entra/AD і обов’язкового TOTP UI отримує сесію Auth. `POST /api/auth/token` з тілом `{"audience":"obs-backoffice-api"}`, cookie й CSRF видає непрозорий Bearer-токен на строк до 5 хвилин. UI тримає його в пам’яті й додає `Authorization: Bearer ...` до запитів цього бізнес-API; cookie Auth сюди передавати не потрібно. Детальний flow: [Auth API](../obs-backoffice-auth/docs/api.md).

Кожен запит `/api/backoffice/v1/**` перевіряє IP allowlist, а потім викликає `obs.backoffice.auth.v1.AuthAccessService/ResolveAccessContext` через mTLS із фіксованим audience й перевіреною IP клієнта. Перевірка не кешується: Auth звіряє токен із живою JDBC-сесією, IP, MFA, активністю працівника й версією його облікових даних. Logout, блокування, зміна ролей або скидання MFA припиняють використання вже виданих токенів. Недоступний Auth або відхилений ним mTLS workload дає `503`, вичерпаний deadline — `504`; доступ не надається.

`employee_profiles` зберігає лише останні спостережені email, ім’я, ролі, активність і `observedAt`. Список профілів — локальна проєкція, а не повний реєстр Auth. `/me` оновлює власну проєкцію; читання `/employees/{employeeId}` та операції з персональними дозволами звіряють працівника через захищений `ReadEmployee`. Дозволи бізнес-API не змінюють ролі Auth.

## REST API

Усі наведені шляхи починаються з `/api/backoffice/v1`. Запити мають формат JSON. Захищені відповіді мають `Cache-Control: no-store`.

| Метод і шлях | Доступ і призначення |
| --- | --- |
| `GET /me` | Кожен автентифікований працівник: профіль, `mfaVerifiedAt`, персональні дозволи |
| `GET /employees?page=0&size=20` | `ADMIN`, `SUPER_ADMIN`, `SECURITY`, `REGULATOR`: спостережені профілі; size 1–100 |
| `GET /employees/{employeeId}` | Власний профіль або ті самі чотири ролі: актуальне читання з Auth |
| `GET /employees/{employeeId}/permissions` | Власні дозволи або ті самі чотири ролі |
| `PUT /employees/{employeeId}/permissions/{code}` | `ADMIN` або `SUPER_ADMIN`: призначити дозвіл; HTTP 204 |
| `DELETE /employees/{employeeId}/permissions/{code}` | `ADMIN` або `SUPER_ADMIN`: відкликати дозвіл; HTTP 204 |
| `GET /permissions` | `ADMIN`, `SUPER_ADMIN`, `SECURITY`, `REGULATOR`: каталог |
| `POST /permissions` | Лише `SUPER_ADMIN`: створити код, audience, опис; HTTP 201 |
| `PATCH /permissions/{code}` | Лише `SUPER_ADMIN`: змінити audience/опис |
| `DELETE /permissions/{code}` | Лише `SUPER_ADMIN`; призначений дозвіл видалити не можна |
| `POST /reports/activity` | Звіт за компанією або клієнтським користувачем. [Права, межі доступу та приклад запиту](docs/business-api.md#звіти-про-активність) |
| `POST /reports/activity.csv` | Завантаження звіту за тими самими умовами, до 5000 подій |
| `POST /reports/operations`, `POST /reports/operations.csv` | [Проходження операцій](docs/business-api.md#проходження-операцій): етапи, тривалість, причини відмов |
| `POST /reports/reviews`, `POST /reports/reviews.csv` | [Робота банку](docs/business-api.md#робота-банку): черги рішень за правами працівника |
| `GET /audit-log` | `SUPER_ADMIN`, `SECURITY`, `REGULATOR`: пошук за employeeId, action, from, to, page, size |

Звичайний `ADMIN` може призначати й відкликати лише неадміністративні дозволи працівнику, набір ролей якого дорівнює `MANAGER`. Namespace `backoffice.*` і сегменти `admin`, `administrator`, `super_admin`, `security`, `auth`, `identity`, `permissions`, `roles` захищені; їх адмініструє лише `SUPER_ADMIN`. Новий дозвіл можна призначити тільки активному працівнику Auth. Каталог має коди формату `corporate.client.read`; audience описує цільове бізнес-API. Персональні дозволи не надають доступу до керування цим сервісом замість перевірки ролей.

Приклад створення елемента каталогу:

```json
{"code":"corporate.client.read","audience":"obs-bank-corporate-api","description":"Перегляд клієнтів"}
```

API `/staff` із створенням працівника, зміною ролі, блокуванням та скиданням пароля прибрано. Ці операції належать Backoffice Auth. Старий `StaffAccessContextService` у proto залишений як довідковий контракт; його реалізації цей сервіс не публікує. `/customer-users` керує клієнтами банку; їхні identity, ролі та сесії відокремлені від працівників.

## Конфігурація і запуск

Для запуску потрібен SunJSSE з `X25519MLKEM768` (перевірено на Temurin 25.0.5.1). [Спільна політика TLS 1.3](../obs-tls/README.md) забороняє класичний обмін ключами. Перед прямим викликом Maven виконайте `mvn -f ../obs-tls/pom.xml install`.

Потрібні Java 25, Maven 3.9+, власна PostgreSQL 18 і запущений Auth. [.env.example](.env.example) містить назви змінних; Spring Boot не читає `.env` автоматично, передайте його значення середовищу процесу.

| Змінна | Призначення |
| --- | --- |
| `BACKOFFICE_DB_URL`, `BACKOFFICE_DB_USERNAME`, `BACKOFFICE_DB_PASSWORD` | Власна БД бізнес-сервісу |
| `BACKOFFICE_HTTP_PORT` | HTTP порт, типово 8080 |
| `BACKOFFICE_AUTH_ENDPOINT` | Внутрішній gRPC endpoint Auth, наприклад `localhost:9097` |
| `BACKOFFICE_AUTH_CLIENT_CERTIFICATE`, `BACKOFFICE_AUTH_CLIENT_PRIVATE_KEY` | PEM client certificate і приватний ключ PKCS#8 для mTLS; перечитуються щохвилини |
| `BACKOFFICE_AUTH_CA` | PEM CA для перевірки сервера Auth |
| `BACKOFFICE_REPORT_ENDPOINT` | Адреса gRPC сервісу звітів, наприклад `obs-report-service:9090` |
| `BACKOFFICE_ACTIVITY_SCOPES` | Доступ менеджерів до звітів за конкретними компаніями чи користувачами. Порожній список забороняє доступ менеджерам |
| `BACKOFFICE_ALLOWED_CIDRS` | Дозволені IPv4/IPv6 адреси/CIDR через кому; порожньо забороняє HTTP |
| `BACKOFFICE_TRUSTED_PROXY_CIDRS` | CIDR контрольованих безпосередніх проксі |
| `BACKOFFICE_UI_ORIGINS` | Явні origins UI для CORS; бізнес-API використовує Bearer без cookie |
| `BACKOFFICE_OTLP_ENDPOINT`, `BACKOFFICE_TRACE_SAMPLE_RATE` | Endpoint телеметрії й частка трасування |

Налаштуйте Auth з `BACKOFFICE_AUTH_GRPC_READERS=spiffe://obs.local/backoffice-service`. Цей URI має бути єдиним SPIFFE URI SAN клієнтського сертифіката бізнес-сервісу; CN та заголовки не визначають workload identity. Auth вимагає довірений клієнтський сертифікат; бізнес-сервіс перевіряє CA й hostname його сервера. mTLS потрібен також локально. Audience фіксований як `obs-backoffice-api`, deadline — 1500 ms. Якщо endpoint не заданий, захищений HTTP повертає `503 AUTH_UNAVAILABLE`. Транспорт (балансування, повтори, keepalive, ротація сертифікатів) спільний з бізнес-залежностями: [підключення власників даних](docs/business-api.md#підключення-власників-даних).

Для local запустіть `./scripts/dev-certificates.sh` у сусідньому `obs-backoffice-auth`: він створить `.local/tls` з CA, server certificate/key та client certificate/key із потрібним SPIFFE SAN. [.env.example](.env.example) уже містить відносні client-шляхи, якщо Java запускається з кореня цього репозиторію. Матеріали діють 30 днів, каталог не перезаписується; production використовує PKI банку. CA private key не передається бізнес-сервісу.

Auth і бізнес-API повинні визначати ту саму кінцеву IP клієнта. `X-Forwarded-For` враховується лише від явно довірених проксі, справа наліво до першої недовіреної адреси. Залишайте `server.forward-headers-strategy=none`. HTTPS налаштовується на зовнішньому reverse proxy; health probes також потребують дозволеної IP.

```bash
./scripts/verify.sh
SPRING_PROFILES_ACTIVE=dev java -jar target/obs-backoffice-service-0.1.0-SNAPSHOT.jar
```

`verify.sh` спочатку звіряє скопійовані protobuf-контракти з репозиторіями власників, перевіряє сусідній Backoffice Auth, потім цей сервіс, передаючи зібраний Auth jar для інтеграційних перевірок. Для цього скрипта потрібні сусідні репозиторії; сам Backoffice збирається через `mvn verify` із власних proto без залежностей від executable JAR інших сервісів. Docker потрібен тестам із PostgreSQL. Перевірки використовують тестові CA й ізольовані БД; реальні Entra/AD у них не підключаються. Тести gRPC адаптерів перевіряють mTLS, actor, precision сум, body/path, ідемпотентність та безпечні помилки; HTTP перевіряє MFA, ролі й актуальні дозволи.

## Міграція на єдину identity

`V5__auth_boundary.sql` переносить попередні `staff`, `staff_permissions`, `login_attempts`, `sessions`, `refresh_tokens` та `audit_log` до `backoffice_legacy`, зберігаючи історичні дані. Копія попереднього каталогу `permissions` також архівується, а legacy-grants посилаються на цю копію. Активний каталог можна змінювати незалежно від архіву. Нові `employee_profiles`, `employee_permissions` й аудит починаються без автоматичного перенесення облікових записів або призначень. UUID старого працівника не стає UUID Auth.

Для наявної інсталяції окремо створіть/звірте працівників у Auth, погодьте відповідність legacy → Auth `employeeId` та заново призначте дозволи через захищений API. Архів містить історичні credentials; доступ до `backoffice_legacy` і строки його зберігання визначає оператор. Міграція не активує старі сесії, паролі, ролі чи grants.

## Наступні етапи

Окремий UI ще не реалізовано. Потребують окремої роботи запрошення й відновлення пароля, recovery-фактори MFA, синхронізація блокування Entra/AD, екран активних сесій та перевірка інтеграцій із реальними каталогами. Схема підрозділів, посад, лімітів і делегування з reference-проєкту також не переносилася в цей етап.

Наявні платіжні ліміти застосовуються на один платіж. Добові/місячні бюджети, ліміти підписантів, портфелі компаній працівника та подвійне погодження змін потребують окремої бізнес-моделі. Дозволи працівника цього етапу діють глобально для відповідної операції. Проби й зовнішній UI не перевірялися на deployed-середовищі; endpoints, PKI й allowlists налаштовує оператор.

## Центральний аудит

Локальний пакет `ua.obs.backoffice.audit` формує `AuditEvent` з контракту `obs-audit-api`. Реальна зміна й запис `backoffice.audit_outbox` виконуються в одній транзакції власної БД; replay/no-op не створює нового факту. Відмови бізнес-методів після rollback та відхилені запити на явно визначені mutation endpoints записуються окремо. Звичайні reads не покриваються. Дані повідомлень, документів, секрети й токени не серіалізуються.

Вбудований Kafka relay доставляє raw protobuf JSON до `obs.audit.events.v1` з `acks=all`, idempotence, lease/fencing, повтором незмінного event ID та порядком pending rows одного ключа. Доставка at-least-once; consumer дедуплікує event ID. Спочатку розгорнути сумісний audit consumer, включно з підтримкою ANONYMOUS, і topic/producer ACL, потім цей сервіс.

- `OBS_AUDIT_RELAY_ENABLED` (типово `true`) керує relay; `false` зупиняє доставку, але outbox продовжує накопичуватися.
- `OBS_AUDIT_POLL_INTERVAL_MS` (1000), `OBS_AUDIT_BATCH_SIZE` (100), `OBS_AUDIT_PUBLISH_TIMEOUT_MS` (10000) задають межі relay.
- Kafka bootstrap: `OBS_AUDIT_KAFKA_BOOTSTRAP_SERVERS` (типово `kafka:9092`). TLS/SASL налаштовуються стандартними `spring.kafka` properties.
- Контролювати pending backlog/oldest row та карантин consumer; недоступність самої БД може унеможливити запис відмови й залишає bounded operational error у журналі.

Docker build context — батьківська директорія `banking`; Dockerfile збирає локальний audit API перед сервісом. `scripts/verify.sh` також встановлює API перед перевірками.
