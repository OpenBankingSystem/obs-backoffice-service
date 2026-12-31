# Бізнес-операції Backoffice

Усі маршрути мають префікс `/api/backoffice/v1`. UI передає Bearer з Backoffice Auth після MFA; IP allowlist і жива Auth-сесія перевіряються для кожного запиту. Клієнтський token не потрібний: внутрішні виклики використовують привілейований банківський workload із mTLS. Бази даних інших сервісів Backoffice не читає.

## Права працівника

| Група операцій | Читання | Зміни |
| --- | --- | --- |
| Компанії | `corporate.clients.read` | `corporate.clients.manage` |
| Клієнтські користувачі | `customers.users.read` | `customers.users.manage` |
| Корпоративні членства та права | `corporate.memberships.read` | `corporate.memberships.manage` |
| Корпоративні ролі й каталог прав | `corporate.roles.read` | `corporate.roles.manage` |
| Рахунки й платіжні ліміти | `account.limits.read` | `account.limits.manage` |
| [Звіти про активність](#звіти-про-активність) | `reports.activity.read` та дозвіл на компанію або користувача для менеджера | Лише читання й експорт |
| Платежі та історія | `payments.read` | Операцій змін немає |
| [Проходження операцій](#проходження-операцій) | `payments.read` | Лише читання й експорт |
| [Робота банку](#робота-банку) | `fraud.read`, `compliance.read`, `tickets.read` або `acquiring.read` | Лише читання й експорт |
| Картки та команди | `cards.read` | `cards.manage` |
| Зарплатні проєкти та платіжні завдання | `payroll.read` | `payroll.manage` |
| Onboarding та міграції компаній | `onboarding.read` | `onboarding.manage` |
| Антифрод: блокування, watchlist, черга утриманих платежів, мітки | `fraud.read` | `fraud.manage` |
| [Перевірка на санкції](#перевірка-на-санкції) | `compliance.read` | `compliance.manage`, лише `SECURITY` |
| [Еквайринг](#еквайринг) | `acquiring.read` | `acquiring.manage` |
| [Звернення](#звернення) | `tickets.read` | `tickets.manage` |
| [Тексти повідомлень і документів](#тексти-повідомлень-і-документів) | `templates.read` | `templates.manage` |

`ADMIN` та `SUPER_ADMIN` виконують звичайні операції читання та керування. `SECURITY` і `REGULATOR` читають бізнес-дані. `MANAGER` читає за конкретними персональними grants; за окремими grants може змінювати лише компанії, платіжні ліміти та вести звернення клієнтів. Grants на керування користувачами, корпоративними членствами/ролями, картками, зарплатними проєктами чи onboarding не розширюють повноваження менеджера. Grants перевіряються в БД на кожному запиті; відкликання застосовується до наступного запиту.

`fraud.read` мають ті самі привілейовані читачі. `fraud.manage` має лише `SECURITY`. Блокування клієнтів, рішення щодо утриманих платежів і мітки шахрайства — рішення служби безпеки, а не адміністрування; `ADMIN` і `SUPER_ADMIN` їх лише переглядають.

Account-policy містить лише `limits`; права рахунків належать overrides корпоративного членства в Access. Запис виконує Account з атомарним expectedRevision. Дозволи для звичайних бізнес-операцій діють глобально. Звіти про активність мають додаткові обмеження. Центральний аудит доступний лише `SUPER_ADMIN`, `SECURITY`, `REGULATOR`, як і локальний `/audit-log`.

## Каталог інтеграцій та зведена картка

`GET /integrations` доступний кожному автентифікованому працівнику й повертає назви сервісів, маршрути, права та статус `INTEGRATED`, `CONTRACT_REQUIRED` або `INFRASTRUCTURE`. `configured` повідомляє лише про заданий endpoint; адреси, credentials та стан мережі не повертаються. Каталог не надає доступу до операцій.

`GET /companies/{clientId}/overview` потребує `corporate.clients.read`. Спершу читається компанія; відсутня компанія припиняє запит. Після цього паралельно читаються дозволені працівнику accounts, accountPolicy, memberships, roles, payments, cards та payrollProjects. Кожен preview обмежено 20 записами; owner page tokens збережені, payroll використовує page/size. Стани розділів: `AVAILABLE` із data, `FORBIDDEN` без виклику власника, `UNAVAILABLE` із безпечним code. `observedAt` — час формування відповіді; це окремі читання, без спільного snapshot між БД.

## Компанії

| Метод і шлях | Дані |
| --- | --- |
| `GET /companies` | `pageSize` 1–100, `pageToken`, optional `kind`, `state` |
| `GET /companies/{clientId}` | Картка Corporate |
| `POST /companies` | Тіло `ClientDetails`, `Idempotency-Key` |
| `PUT /companies/{clientId}/details` | `{expectedRevision, details}`, `Idempotency-Key` |
| `PUT /companies/{clientId}/state` | `{expectedRevision, state}`, `Idempotency-Key` |

Внутрішні clientId — UUID v7, повернені Corporate, доступні лише у захищеному банківському API. Тип, `identifier` і `bankReference` незмінні. При зміні реквізитів ці поля заборонено передавати; Backoffice отримує їх із Corporate. `details` повністю замінює змінні реквізити: відсутнє optional-поле очищується. Стан приймає `PENDING`, `ACTIVE`, `SUSPENDED`, `CLOSED` або повний protobuf enum; допустимі переходи визначає Corporate, CLOSED остаточний. Фізичного видалення немає.

Контракт полів: [client_registry.proto](../src/main/proto/obs/corporate/v1/client_registry.proto).

## Клієнтські користувачі

| Метод і шлях | Дані |
| --- | --- |
| `GET /customer-users` | `pageSize` 1–100, `pageToken`, `search` до 100 символів |
| `GET /customer-users/{userId}` | Повний профіль User Profile |
| `POST /customer-users/identities` | `{sourceSystem, sourceSubjectId}`, `Idempotency-Key`; повертає userId |
| `POST /customer-users` | `{userId, personal, settings?}`, `Idempotency-Key` |
| `PATCH /customer-users/{userId}` | `{expectedVersion, personal, updateMask}`, `Idempotency-Key` |
| `GET /customer-users/{userId}/settings` | Безпечна проєкція налаштувань і поточна version |
| `PATCH /customer-users/{userId}/settings` | `{expectedVersion, settings, updateMask}`, `Idempotency-Key` |
| `GET /customer-users/{userId}/identity-status` | Статус і securityVersion клієнтського Auth |
| `PUT /customer-users/{userId}/identity-status` | `{expectedSecurityVersion, status}`, `Idempotency-Key` |

Ручне створення має два явні кроки: provision identity → create profile. Якщо другий крок не завершився, його можна повторити окремо; транзакції між сервісами немає. Для кожного кроку використовуйте власний стабільний Idempotency-Key. `sourceSubjectId` — непрозорий ідентифікатор джерела, а не пароль чи податковий номер. Identity спочатку PENDING; активація належить onboarding-процесу. Окремі маршрути onboarding нижче повертають activation material лише на авторизовані команди початку/відновлення.

Список повертає короткі `UserSummary` без документів. Повний профіль містить персональні дані, але не облікові секрети. Для PATCH FieldMask у protobuf JSON — рядок, наприклад `"email,phoneNum"`; відсутні у mask поля не змінюються. Версію беріть із попереднього GET.

Статус допускає лише `IDENTITY_STATUS_ACTIVE` ↔ `IDENTITY_STATUS_BLOCKED`. PENDING не можна активувати через цей endpoint, CLOSED не відкривається повторно. Кожна зміна статусу збільшує securityVersion, відкликає клієнтські сесії й refresh secrets; старий pending MFA після block → unblock не завершує вхід. Employee actor береться з перевіреного контексту; підміна body/path/actor відхиляється.

Контракти: [user_profile.proto](../src/main/proto/obs/userprofile/v1/user_profile.proto), [auth.proto](../src/main/proto/obs/auth/v1/auth.proto).

## Погодження другим працівником

Жоден працівник сам не може надати комусь контроль над компанією. Ці запити відповідають `202` і лише створюють запит на зміну; власник даних дізнається про неї після рішення **іншого** працівника:

| Запит | Вид зміни | Хто погоджує |
| --- | --- | --- |
| `POST /companies/{clientId}/memberships` | `MEMBERSHIP_GRANT` | `corporate.memberships.manage` |
| `PUT /companies/{clientId}/memberships/{profileId}` | `MEMBERSHIP_REPLACE` | `corporate.memberships.manage` |
| `POST`, `PUT /companies/{clientId}/roles…` | `ROLE_CREATE`, `ROLE_REPLACE` | `corporate.roles.manage` |
| `PUT /companies/{clientId}/account-policy` | `ACCOUNT_POLICY_REPLACE` | `account.limits.manage` |
| `POST /companies/{clientId}/signature-matrix/reset` | `SIGNATURE_MATRIX_RESET` | `corporate.memberships.manage` |
| `POST /companies/{clientId}/onboarding`, `POST /company-migrations` | `ONBOARDING_BEGIN`, `COMPANY_MIGRATION_BEGIN` | `onboarding.manage` |

**Виняток — забрати доступ можна одразу.** `PUT` членства, який лише змінює status на `BLOCKED`, `REVOKED` або `DISMISSED` за незмінної `policy` і поточної revision, виконується без погодження й відповідає `200`. Повернення доступу потребує погодження.

| Метод і шлях | Призначення |
| --- | --- |
| `GET /change-requests` | `open` (типово `true`), `page`, `size` 1–100. Без вмісту зміни |
| `GET /change-requests/{id}` | Повна зміна в `payload` — лише тим, хто може її погодити |
| `POST /change-requests/{id}/approve` | Погодити й виконати |
| `POST /change-requests/{id}/reject` | Відхилити; автор так відкликає власний запит |

- Стани: `PENDING`, `EXECUTING`, `EXECUTED`, `FAILED`, `REJECTED`, `EXPIRED`. Запит діє 7 діб.
- `EXECUTING` після `503`/`504` означає, що результат не підтверджено. Той самий працівник повторює `approve`: ключ ідемпотентності не змінюється, тому дія не подвоїться.
- `payload` може містити персональні дані. Він стирається після рішення або завершення строку; дайджест залишається для перевірки повторів.
- Коди: `SECOND_EMPLOYEE_REQUIRED` (403), `CHANGE_ALREADY_DECIDED`, `CHANGE_EXPIRED`, `CHANGE_IN_PROGRESS`, `IDEMPOTENCY_CONFLICT` (409), `PHONE_REQUIRED` (400).
- Аудит: `CHANGE_REQUESTED`, `CHANGE_APPROVED`, `CHANGE_EXECUTED`, `CHANGE_REJECTED` з ідентифікатором зміни та автором.
- Після виконання чинні `OWNER` компанії отримують сповіщення через Notification. Потрібні `BACKOFFICE_NOTIFICATION_ENDPOINT` і workload Backoffice серед producers з realm `CLIENT`. Невдале сповіщення не скасовує зміну, але лишає в аудиті `OWNER_NOTICE` / `FAILED`.

У банку мають працювати щонайменше два працівники з відповідним правом.

### Скидання матриці підписів

Чинну матрицю змінюють лише підписи її поточних підписантів. Якщо підписант більше не може підписати (звільнився, помер, втратив доступ), компанія сама її не змінить. Тоді банк перевіряє повноваження заявника за документами і скидає матрицю: `POST …/signature-matrix/reset` з `expectedRevision` (з `GET …/signature-matrix`) і `reason` для другого працівника.

Скидання не призначає нових підписантів. До нового налаштування компанія не може почати підписання жодного документа, а нову матрицю зберігає один користувач із правами на неї, тож спершу перевірте, хто має ці права. Незавершена зміна матриці відкликається. Уже відкриті запити на підпис зберігають попередніх підписантів.

## Корпоративні права користувача

| Метод і шлях | Дані |
| --- | --- |
| `GET /companies/{clientId}/memberships` | optional `userId`, `pageSize`, `pageToken`; усі статуси |
| `GET /customer-users/{userId}/memberships` | optional `clientId`, `pageSize`, `pageToken` |
| `GET /companies/{clientId}/memberships/{profileId}` | Членство, ролі, overrides, строки, revision |
| `POST /companies/{clientId}/memberships` | `{userId, policy}`, `Idempotency-Key` |
| `PUT /companies/{clientId}/memberships/{profileId}` | `{expectedRevision, status, policy}`, `Idempotency-Key` |

`policy.roles` містить коди ролей із каталогу відповідної компанії (зокрема default `VIEWER`, `OPERATOR`, `APPROVER`, `OWNER`). `policy` також містить точні ALLOW/DENY overrides, `validFrom`, `validUntil`, посаду. PUT повністю замінює політику; status дозволяє блокувати або відкликати членство відповідно до правил Corporate Access. Компанія та користувач членства незмінні. URI компанії A не дозволяє читати чи змінювати членство B. Відповідь також показує наявну `vacation` з `from`/`until`.

Це налаштовані права членства. Остаточний дозвіл клієнтської операції також залежить від актуальної identity, стану компанії, строків членства та політики ресурсу. [access.proto](../src/main/proto/obs/access/v1/access.proto) містить дозволені поля.

## Рахунки та ліміти

| Метод і шлях | Дані |
| --- | --- |
| `GET /companies/{clientId}/accounts` | `pageSize` 1–100, `pageToken` |
| `GET /companies/{clientId}/account-policy` | Поточна політика, revision; без політики revision=0 |
| `GET /companies/{clientId}/users/{userId}/account-policy` | Налаштовані платіжні ліміти користувача |
| `PUT /companies/{clientId}/account-policy` | `{expectedRevision, definition}`, `Idempotency-Key`; `definition` містить лише `limits`. Права людей на окремі рахунки — ALLOW/DENY на `ACCOUNT / accountId` у політиці членства (memberships) |

`definition` має лише `limits`; заміна повна. Account перевіряє формат user/account selectors та належність рахунків компанії; userId залишається посиланням на користувача в Access. Ліміт — на один платіж у цілих minor units; `maxAmountMinor` не є добовим/місячним бюджетом. `enabled=false` вимикає цей cap, тому не слід використовувати його для блокування платежів. Відсутність збіглого увімкненого ліміту означає відсутність цього cap; інші перевірки прав залишаються.

Кожен limit має рівно один `userId` або `accountId`, currency і maxAmountMinor/enabled з presence. Щоб змінити один ліміт, прочитайте всю поточну політику, змініть потрібний елемент і передайте повну definition та revision. User-policy повертає конфігурацію; він не обчислює остаточні права користувача в Auth/Access. Бюджети за період, резервування суми й компанійний загальний cap не додавалися.

Контракти: [account.proto](../src/main/proto/obs/account/v1/account.proto), [backoffice_account.proto](../src/main/proto/obs/account/v1/backoffice_account.proto).

## Платежі

`GET /payments` приймає optional `clientId`, `state`, `type`, `currency`, `createdFrom`, `createdTo`, `page` 0–10000, `size` 1–100. Приклад:

```text
/api/backoffice/v1/payments?state=DRAFT&type=DOMESTIC&currency=UAH&page=0&size=50
```

`GET /payments/{paymentId}` показує платіж; `GET /payments/{paymentId}/history` — історію з page/size. Обидва підтримують optional clientId для звірки компанії. Статуси: DRAFT, READY, AUTHORIZED, QUEUED, SENDING, IN_BANK, EXECUTED, REJECTED, FAILED, CANCELLED. Типи: DOMESTIC, INSTANT, INTERNAL, DOMESTIC_FX, SWIFT. Currency — три великі літери або три цифри. Інтервал UTC `[createdFrom, createdTo)`; порожній/зворотний інтервал заборонений.

Операції підписання, authorization, submit, retry, скасування або зміни банківського статусу через Backoffice не публікуються. Перегляд записується в окремий аудит Payment і не змінює revision або історію виконання платежу. [payment_backoffice.proto](../src/main/proto/obs/payment/v1/payment_backoffice.proto).

## Антифрод

Усі маршрути — під `/fraud`; власник даних — `obs-anti-fraud-service` (`RiskControlService`).

| Маршрут | Право | Призначення |
| --- | --- | --- |
| `GET /fraud/blocks` | `fraud.read` | Блокування: `userId` або `clientIp` (мережеві блокування, що покривають адресу), `includeInactive`, `pageSize` 1–100, `pageToken` |
| `POST /fraud/blocks/search` | `fraud.read` | Пошук у watchlist за номером. Номер передається лише в тілі (`counterparty.kind`, `counterparty.value`), ніколи в URL |
| `POST /fraud/blocks` | `fraud.manage` | Нове блокування, `Idempotency-Key` обов'язковий. Рівно один `subject`: `userId`, `network` (канонічний CIDR, не ширше IPv4 /16 або IPv6 /32) чи `counterparty` (`COUNTERPARTY_KIND_ACCOUNT`, `_TAX_ID`, `_PHONE`, `_CARD`). `effect` — `BLOCK_EFFECT_STEP_UP` або `BLOCK_EFFECT_DENY`; `expiresAt` — не пізніше ніж через 90 днів; `caseReference` — номер кейсу, а не вільний текст. HTTP 201 |
| `POST /fraud/blocks/{blockId}/lift` | `fraud.manage` | Зняття блокування з `caseReference`. Повторне зняття нічого не змінює |
| `GET /fraud/payment-reviews` | `fraud.read` | Утримані платежі, найтерміновіші першими: усі правила, що спрацювали, лише маски номерів. `includeClosed`, `pageSize`, `pageToken` |
| `POST /fraud/payment-reviews/{assessmentId}/resolution` | `fraud.manage` | `outcome` — `REVIEW_OUTCOME_RELEASE` (лише з `ASSESSMENT_LABEL_LEGITIMATE`) або `REVIEW_OUTCOME_REJECT`; `label`; `caseReference`. `ASSESSMENT_LABEL_CONFIRMED_FRAUD` автоматично додає рахунок отримувача до watchlist на 90 днів. Закрита чи прострочена перевірка — 409 |
| `POST /fraud/authentication-decisions/{decisionId}/labels` | `fraud.manage` | Мітка рішення щодо входу: `label`, `caseReference`. HTTP 204 |

Номери рахунків, ЄДРПОУ/РНОКПП, телефонів і карток Backoffice не зберігає і не пише в аудит. Antifraud зберігає лише їхні HMAC-відбитки та маски на кшталт `UA…6001`. Автоматичні блокування мають `placedByPolicy` (`SECOND_FACTOR_FAILURES`, `WATCHLISTED_CONTACT`, `CONFIRMED_FRAUD`) замість `placedByEmployeeId` і знімаються так само. Кожна дія проходить через бізнес-аудит Backoffice; antifraud додатково фіксує працівника, workload і кейс. [risk_control.proto](../src/main/proto/obs/antifraud/v1/risk_control.proto).

## Корпоративні ролі та каталог прав

| Метод і шлях | Дані |
| --- | --- |
| `GET /corporate-permissions` | Підтримувані Access пари featureCode/action, доступні для рольових grants |
| `GET /companies/{clientId}/roles` | `pageSize` 1–100, `pageToken` |
| `GET /companies/{clientId}/roles/{name}` | Поточна роль і revision |
| `POST /companies/{clientId}/roles` | `{name, permissions}`, `Idempotency-Key` |
| `PUT /companies/{clientId}/roles/{name}` | `{expectedRevision, permissions}`, `Idempotency-Key`; повна заміна |

`name` має формат `[A-Z][A-Z0-9_]{0,63}`. Елемент permissions містить `featureCode` та `action`; допустимі пари визначає Access. Порожній масив очищує grants. Корпоративні ролі відокремлені від ролей працівника в Auth. Зміни дозволені лише адміністраторам, навіть коли менеджеру призначено manage grant.

## Картки

Базовий шлях `/companies/{clientId}/cards`.

| Метод і суфікс | Дані |
| --- | --- |
| `GET` | `holderId?`, `pageSize` 1–100, `pageToken` |
| `GET /{cardId}` | Маскована картка, controls, limits, wallet statuses, revision |
| `GET /{cardId}/commands/{commandId}` | Стан асинхронної банківської команди |
| `POST /issue` | `{holderId, accountId, providerCode, productCode, form, holderName}`, key; HTTP 202 |
| `POST /{cardId}/commands` | `{expectedRevision, action, reason?, controls?, limits?, wallet?}`, key; HTTP 202 |

Для `UPDATE_CONTROLS` передається лише controls; для `UPDATE_LIMITS` — limits; для дій `*_WALLET` — wallet. Для інших дій ці три поля відсутні. Wallet містить `walletProvider`, `deviceReference`. Limit має category/period/currency/amountMinor/transactionCount. Доменні стани, переходи й перевірка рахунку виконуються Card Management. HTTP 202 означає прийняту команду; завершення перевіряється через command route. PAN, CVV, detokenization та банківські callback результати через Backoffice не передаються.

## Зарплатні проєкти

Базовий шлях `/companies/{clientId}/payroll/projects`; зміни потребують `Idempotency-Key`.

| Суфікс | Методи й призначення |
| --- | --- |
| порожній, `/{projectId}` | GET список/проєкт, POST створення, PUT проєкт |
| `/{projectId}/employees`, `/{employeeId}` під цим шляхом | GET список/працівник, POST створення, PUT працівник |
| `/{projectId}/employees/{employeeId}/compensation` | PATCH `{expectedRevision, details}` |
| `/{projectId}/employees/{employeeId}/time-entries` | GET з from/to/page/size; PUT `/{date}` з `{expectedRevision, details}`; дата body збігається з path |
| `/{projectId}/employees/{employeeId}/reports` | GET список або `/{period}`; PUT `/{period}` із revision/details; period body збігається з path |
| `/{projectId}/reports` | PUT `{reports:[{employeeId,expectedRevision,details}]}`; 1–500 різних працівників |
| `/{projectId}/runs` | GET список; POST `{period,paymentDate,documentNumber,employeeIds?}` для calculate |
| `/{projectId}/runs/{runId}` | GET snapshot розрахунку |
| `/{projectId}/runs/{runId}/finalize` | POST `{expectedRevision}`; створення платіжних завдань власником |
| `/{projectId}/runs/{runId}/payments` | GET платіжні завдання, retries і стани |

PUT проєкту/працівника також має `{expectedRevision,details}`. Списки: size 1–500, page 0–1000000. DTO полів і enum — [PayrollModels.java](../src/main/java/ua/obs/backoffice/web/model/PayrollModels.java). Податкові політики, розрахунок, документи реєстру та idempotency належать Payroll. Runs включають повні snapshots рядків; для великих реєстрів використовуйте малі сторінки, враховуючи межу 4 MiB відповіді. Finalize потребує administrator role; менеджер не може виконати його через grant.

## Onboarding та міграції

| Метод і шлях | Дані |
| --- | --- |
| `POST /companies/{clientId}/onboarding` | loginIdentifier/sourceSystem/sourceSubjectId/personal/settings та policy або pinned rulesVersion/legacy snapshot; key |
| `POST /onboarding/{id}/activation-delivery` | Надіслати ключ активації клієнту; `Idempotency-Key`. Відповідь `{maskedPhone}` |
| `GET /onboarding/{id}` | Стан, виконаний крок, pending operation, стабільна failure reason; без activation secret |
| `POST /onboarding/{id}/resume` | Відновлення наявного workflow з його початковим snapshot; тіло/key не потрібні |
| `POST /company-migrations` | sourceSystem/rulesVersion/employees та рівно один legalEntityId або companyDetails; key |
| `GET /company-migrations/{id}` | Стан і workflow працівників без activation secrets |

Onboarding володіє durable saga, receipts, approved snapshot та викликами учасників. Resume продовжує попередній workflow. **Ключ активації не показується жодному працівнику.** Onboarding надсилає його на `personal.phoneNum` із погодженої заявки, тому телефон обов’язковий. Новий `Idempotency-Key` надсилає повідомлення повторно. Глобальний workload доступ не є портфелем конкретного працівника. [onboarding.proto](../src/main/proto/obs/onboarding/v1/onboarding.proto).

## Звіти про активність

`POST /reports/activity` повертає зведення за весь період і сторінку подій клієнтських користувачів. `POST /reports/activity.csv` завантажує файл за тим самим фільтром. Обидва маршрути потребують живої сесії Backoffice із MFA. Сервіс фіксує перегляд і експорт у локальному журналі та повертає `Cache-Control: no-store`.

- `SUPER_ADMIN`, `SECURITY` та `REGULATOR` можуть переглядати звіти. Роль `ADMIN` доступу не дає.
- Для `MANAGER` потрібні персональний дозвіл `reports.activity.read` із міграції V9 та конкретна компанія або користувач у `BACKOFFICE_ACTIVITY_SCOPES`. Дозвіл перевіряється в БД для кожної сторінки та експорту. Право на звіт не відкриває центральний аудит.
- Задайте у `BACKOFFICE_ACTIVITY_SCOPES` записи через кому. Запис `employeeUUID:company:clientUUID` дозволяє перегляд компанії, зокрема вибірку одного користувача в ній. Запис `employeeUUID:user:userUUID` дозволяє перегляд історії користувача **за всіма компаніями** та подій без компанії. Коли запит містить обидва ID, обов’язковий дозвіл на компанію. Порожній список не дозволяє менеджерам читати звіти. Після зміни змінної перезапустіть Backoffice.
- У `REPORT_BACKOFFICE_READERS` додайте SPIFFE URI Backoffice. У `AUDIT_ACTIVITY_READERS` додайте SPIFFE URI Report. Backoffice передає підтверджений ID працівника у запиті gRPC та метаданих. Поле `employeeId` від браузера відхиляється.

Приклад запиту для перегляду подій одного користувача в межах компанії

```json
{
  "clientId": "019d0100-0000-7000-8000-000000000001",
  "userId": "019d0100-0000-7000-8000-000000000002",
  "from": "2026-03-01",
  "to": "2026-03-31",
  "size": 50
}
```

Обов’язкові `from`, `to` й хоча б один із `clientId` або `userId`. Дати у форматі `YYYY-MM-DD` включають обидва дні за часом `Europe/Kyiv`. Максимум 366 днів, кінцева дата не пізніше сьогодні. Розмір сторінки `size` від 1 до 200, типово 50. Щоб отримати наступну сторінку, передайте `nextPageToken` у полі `pageToken` з тим самим фільтром.

У JSON лічильники `events`, `activeUsers`, `logins`, `profileAccesses` та `counts[].events` передаються числами. `counts` групує події за дією та результатом. `firstOccurredAt`, `lastOccurredAt` і `rows[].occurredAt` містять час у UTC. Поля IP та пристрою у `rows` з’являються лише за наявності відповідних даних у подіях. Входи до системи відбуваються до вибору компанії. Для активності в компанії дивіться на видачі доступу до профілю (`profileAccesses`).

Для CSV вилучіть `size` і `pageToken`. Файл має кодування UTF-8 з BOM і роздільник «крапка з комою». Якщо у вибірці понад 5000 подій, сервер повертає `413 REPORT_TOO_LARGE`. Скоротіть період або додайте фільтр користувача. За зміни кількості подій під час експорту можливий `409 UPSTREAM_CONFLICT`, тоді завантажте звіт ще раз.

## Проходження операцій

`POST /reports/operations` повертає підсумки за операціями одного виду, створеними в періоді, `POST /reports/operations.csv` — ті самі дані файлом. Потрібне право `payments.read`; воно діє на весь банк, бо звіт не містить сум, реквізитів та ідентифікаторів операцій. Перегляд та експорт фіксуються як `OPERATION_REPORT_READ` і `OPERATION_REPORT_EXPORT`.

```json
{ "kind": "PAYMENT", "clientId": "019d0100-0000-7000-8000-000000000001", "from": "2026-03-01", "to": "2026-03-31" }
```

`kind` обов’язковий: `PAYMENT`, `CURRENCY_EXCHANGE` або `DEPOSIT`. `clientId` необов’язковий. Без нього період до 31 дня, з ним до 366. `executed`, `rejected`, `cancelled`, `processing` і `notSubmitted` у сумі дають `created`. `stages[].medianMillis` та `p95Millis` — час від створення, відсутні для етапу без операцій. `failures` рахує події в періоді разом із тимчасовими збоями, тому не дорівнює `rejected`. Результати після `observedTo` не враховані.

## Робота банку

`POST /reports/reviews` і `POST /reports/reviews.csv` приймають `clientId` (необов’язковий), `from`, `to` з тими самими межами, що й проходження операцій. Відповідь містить лише черги, до розділів яких працівник має право читання:

| Черга | Право |
| --- | --- |
| `FRAUD` | `fraud.read` |
| `SANCTIONS` | `compliance.read` |
| `TICKETS` | `tickets.read` |
| `MERCHANTS` | `acquiring.read` |

Без жодного з них — 403. `approved`, `refused`, `closedWithoutDecision` і `open` у сумі дають `opened`. Час у мілісекундах, відсутній без рішень. Перегляд та експорт фіксуються як `REVIEW_REPORT_READ` і `REVIEW_REPORT_EXPORT`.

## Центральний аудит

`POST /audit/events/search` приймає `{filter,size?,pageToken?}`; `POST /audit/events/aggregate` — `{filter,groupBy,limit?}`. Обидва доступні тільки `SUPER_ADMIN`, `SECURITY`, `REGULATOR`. POST використовується для передачі фільтрів у тілі; факти не змінюються.

Filter потребує occurredFrom/occurredTo з UTC інтервалом `[from,to)`. Optional: clientId, actorType/actorId, operations/actions/sources/outcomes/channels, resourceType/resourceId, sessionId, ipAddress. Списки об'єднують значення через OR; різні поля — AND. Unscoped період до 31 дня, scoped до 366 днів; додаткові обмеження визначає Audit. Search size 1–200 (default 50), opaque token має використовувати той самий filter. Aggregate groupBy містить 1–3 різні dimensions; limit 1–1000 (default 100). Enum назви повні: `AUDIT_GROUP_BY_SOURCE`, `AUDIT_OUTCOME_SUCCESS` тощо. Відповідь показує tier HOT/COLD, events/keys та exact string counts. Дані всіх сервісів з'являються після доставки їх outbox до Audit.

## JSON, повтори й помилки

Відповіді gRPC інтеграцій мають форму canonical protobuf JSON: camelCase, повні enum назви, UTC timestamps. Картки та Payroll зберігають enum назви HTTPS API власника, наприклад `SUSPEND`, `PHYSICAL`, `MONTHLY`. Значення int64, зокрема гроші та ревізії, повертаються десятковими рядками для точності JavaScript. Виняток становлять числові лічильники звіту про активність. Optional-поля зберігають presence; zero/default списки й скаляри без presence відображаються.

Запити й відповіді — явні DTO Backoffice (`web.request`, `web.response`, `web.model`), а не proto-повідомлення власників. Нове поле в контракті власника не з’являється у відповіді й не стає доступним для запису, доки його явно не додано до DTO та мапера. int64 у запитах приймається числом або десятковим рядком; enum має точну назву відповідного контракту. snake_case-назви, невідомі поля та поля, які задає сервер (idempotency key, ID зі шляху, actor), відхиляються як `400 INVALID_REQUEST`. CORS для дозволених UI origins включає `Idempotency-Key`.

`Idempotency-Key`: 1–128 символів `[A-Za-z0-9._:-]`. Backoffice прив’язує його до UUID перевіреного працівника; два працівники з однаковим ключем не ділять receipt. Для retry того самого payload повторюйте ключ і початкову revision; для нового payload використовуйте новий ключ та актуальну revision. Атомарність й receipts забезпечує власник даних.

`400` — формат/поля/межі; `401` — немає живого MFA-входу; `403` — права або IP; `404` — ресурс або невідповідність компанії; `409` — конфлікт revision/idempotency; `422` — доменне відхилення HTTPS owner; `429` — власник даних обмежив частоту (`UPSTREAM_RATE_LIMITED`); `503` — залежність не налаштована, недоступна або відхилила mTLS workload Backoffice (зокрема `PERMISSION_DENIED` від Auth); `504` — вичерпано deadline залежності (`UPSTREAM_TIMEOUT`, `AUTH_TIMEOUT`), результат зміни невідомий. Тексти внутрішніх gRPC/HTTP помилок не передаються UI; лог містить лише технічний статус/тип збою. Позитивного кешування Auth/grants немає.

Кожна бізнес-операція пише ATTEMPT до зовнішнього виклику, потім SUCCESS, REJECTED або UNKNOWN. UNKNOWN означає, що після мережевого збою/таймауту зміна могла бути виконана: повторюйте той самий Idempotency-Key. Локальний аудит і чужа транзакція не є спільною транзакцією. В аудиті містяться employee UUID, операція, correlation ID і UUID ресурсу; payload, PII, tokens та secrets не записуються.

## Підключення власників даних

Backoffice використовує `BACKOFFICE_SERVICE_TLS_CERTIFICATE`, `BACKOFFICE_SERVICE_TLS_PRIVATE_KEY`, `BACKOFFICE_SERVICE_TLS_CA`. Сертифікат клієнта має єдиний SPIFFE URI, наприклад `spiffe://obs.local/backoffice-service`. CA повинен перевіряти серверні сертифікати всіх configured peers; hostname перевіряється. Ключ — PEM PKCS#8 (`BEGIN PRIVATE KEY`). Сертифікат, ключ і CA перечитуються щохвилини: після ротації нові TLS-з’єднання використовують нові файли без перезапуску, а нечитабельні файли залишають попередні. Для Report час очікування становить 15 секунд, для решти залежностей 1500 мс. Нижче адреси для окремих контейнерів/Service DNS, не для всіх процесів на одному localhost-порту.

Канали створює Spring gRPC, тож кожен виклик має trace context і метрики OpenTelemetry. Endpoint — `host:port` або URI резолвера; адреса без порту відхиляється при старті. Виклики розподіляються `round_robin` між усіма адресами, які повертає DNS: щоб навантаження йшло на всі поди власника, вказуйте headless Service (`dns:///obs-account-service-headless:9090`); звичайний ClusterIP дає одну адресу. `UNAVAILABLE` повторюється до трьох спроб у межах того самого deadline (усі зміни мають idempotency key). З’єднання без викликів закривається через 2 хвилини, щоб не використовувати мовчки розірване NAT/LB з’єднання; keepalive-ping (5 хв) перевіряє peer лише під час викликів, бо gRPC-сервери за замовчуванням відхиляють частіші ping. Ці параметри — у `spring.grpc.client.default-channel` та `GrpcChannelPolicy`.

| Змінна Backoffice | Приклад endpoint | Allowlist у власника |
| --- | --- | --- |
| `BACKOFFICE_CORPORATE_ENDPOINT` | `obs-corporate-service:9090` | `CORPORATE_READERS`, `CORPORATE_WRITERS` |
| `BACKOFFICE_ACCOUNT_ENDPOINT` | `obs-account-service:9090` | `ACCOUNT_BACKOFFICE_READERS`, `ACCOUNT_BACKOFFICE_WRITERS` |
| `BACKOFFICE_IDENTITY_ENDPOINT` | `obs-auth-service:9090` | `AUTH_PROVISIONING_CALLERS`, `AUTH_IDENTITY_ADMINISTRATORS` |
| `BACKOFFICE_PROFILES_ENDPOINT` | `obs-user-profile-service:9093` | `PROFILE_READERS`, `PROFILE_CREATORS`, `PROFILE_EDITORS`, `PROFILE_SETTINGS_READERS`, `PROFILE_SETTINGS_EDITORS` |
| `BACKOFFICE_ACCESS_ENDPOINT` | `obs-corporate-access-service:9094` | `ACCESS_ADMINISTRATORS` |
| `BACKOFFICE_PAYMENT_ENDPOINT` | `obs-payment-service:9090` | `PAYMENT_BACKOFFICE_READERS` |
| `BACKOFFICE_FRAUD_ENDPOINT` | `obs-anti-fraud-service:9096` | `FRAUD_OPERATORS` |
| `BACKOFFICE_REPORT_ENDPOINT` | `obs-report-service:9090` | `REPORT_BACKOFFICE_READERS` |
| `BACKOFFICE_AUDIT_ENDPOINT` | `obs-audit-service:9090` | `AUDIT_BACKOFFICE_READERS` |
| `BACKOFFICE_ONBOARDING_ENDPOINT` | `obs-onboarding-service:9097` | `ONBOARDING_ADMINISTRATORS` |
| `BACKOFFICE_SIGNATURE_MATRIX_ENDPOINT` | `obs-signature-matrix-service:9090` | `SIGNATURE_ADMINISTRATORS` |
| `BACKOFFICE_CARDS_URL` | `https://obs-card-management-service:8080` | `CARDS_READERS`, `CARDS_WRITERS` |
| `BACKOFFICE_PAYROLL_URL` | `https://obs-payroll-service:8080` | `PAYROLL_READERS`, `PAYROLL_WRITERS` |

Додайте URI Backoffice до кожного потрібного allowlist, зберігши чинні дозволи інших workload. Account і Payment мають окремі backoffice-групи; не додавайте цей URI до delegated customer або bank-sync/signing груп. Access admin не перетинається з customer query workloads. Порожні списки власників забороняють RPC. Порожній endpoint Backoffice дає 503 для відповідної операції; API не використовує клієнтський bearer або локальну копію чужої БД як fallback.

Спочатку розгорніть additive контракти й міграції власників: Account employee audit/receipts, Payment read audit, Auth status receipts/securityVersion MFA proof, User Profile/Access query APIs. Потім підключіть Backoffice з V6 capabilities. Corporate використовує чинний system API. Власники не довіряють employee ID від браузера: Backoffice авторизує людину, а mTLS peer перевіряє окремий довірений workload. Employee attribution у metadata/body доповнює аудит і не надає workload identity.

HTTPS інтеграції приймають тільки origins із `https://`, без userinfo, path, query та fragment. TLS використовує той самий `BACKOFFICE_SERVICE_TLS_*`, перевіряє CA й hostname, перечитує файли щохвилини. Redirects не виконуються; bearer/cookie браузера не пересилаються. Відповідь обмежена 4 MiB, deadline — 1500 ms. HTTP повторів немає: після UNKNOWN повторіть той самий employee-scoped key. Owner фіксує workload; людський actor окремо фіксується бізнес-аудитом Backoffice. Не додавайте Backoffice до card callbacks/detokenizers, payment signing або customer delegated allowlists.

Скопійовані контракти, включно з Onboarding і Report, звіряються `scripts/check-contracts.sh`. Audit query stubs надходять із наявного `obs-audit-api`, який `verify.sh` збирає перед перевірками. Тести компонентів працюють із реальними PostgreSQL і mTLS, а адаптери — з контрольованими gRPC/HTTPS peers; спільне production/dev-stack розгортання та UI не виконувались.

## Перевірка на санкції

Збіги, які знайшов `obs-compliance-service`, чекають на рішення працівника. Поки рішення немає, платіж не відправляється.

| Запит | Право |
| --- | --- |
| `GET /api/backoffice/v1/compliance/cases?state=OPEN&clientId&size&pageToken` | `compliance.read` |
| `GET /api/backoffice/v1/compliance/cases/{id}` | `compliance.read` |
| `POST /api/backoffice/v1/compliance/cases/{id}/decision` | `compliance.manage` |
| `GET /api/backoffice/v1/compliance/lists` | `compliance.read` |

Тіло рішення: `{"expectedRevision": 1, "decision": "CLEARED", "reason": "Інша дата народження"}`. `CLEARED` — це інша особа, платіж можна відправити знову. `CONFIRMED` — збіг підтверджено, платіж лишається заблокованим. Рішення остаточне й діє лише для цього платежу. Якщо в списках з'явиться новий збіг, справа відкриється знову. Підключення — `BACKOFFICE_COMPLIANCE_ENDPOINT` і SPIFFE identity Backoffice у `COMPLIANCE_REVIEWERS`.

## Тексти повідомлень і документів

`/api/backoffice/v1/text-templates`: список (`?category=MESSAGE|DOCUMENT|APPLICATION`), `GET /{code}/{language}`, `PUT /{code}/{language}` (ревізія `0` створює), `POST …/preview`, `POST …/publish`. Останній автор не може опублікувати свій текст: `obs-template-service` відповість відмовою. Правила текстів описані в його README. Підключення — `BACKOFFICE_TEMPLATE_ENDPOINT` і SPIFFE identity Backoffice у `TEMPLATE_ADMINISTRATORS`.

## Еквайринг

`/api/backoffice/v1/acquiring/merchants`: `GET ?state=SUBMITTED&size=50&pageToken=` — підписані заявки або магазини в іншому стані; `POST /{id}/approve` з `{expectedRevision, rateBasisPoints, fixedFeeMinor, processingMerchantId}` (150 — це 1,5 %); `POST /{id}/reject` з `{expectedRevision, reasonCode}`; `POST /{id}/state` з `{expectedRevision, state, reasonCode}`, де `state` — `ACTIVE`, `SUSPENDED` або `CLOSED`. Рішення приймають ADMIN і SUPER_ADMIN. Адреса — `BACKOFFICE_ACQUIRING_ENDPOINT`; identity бек-офісу додайте до `ACQUIRING_BACKOFFICE`.

## Звернення

`/api/backoffice/v1/tickets` — листування з клієнтами всіх груп підтримки.

| Запит | Дія |
| --- | --- |
| `GET ?queue=UNASSIGNED&state=&query=&clientId=&page=0&size=50` | Список і `total`. `queue`: `UNASSIGNED` (нові без виконавця, найдавніші перші), `MINE`, `ALL` |
| `GET /{id}?page=0&size=100` | Звернення та повідомлення від найдавнішого, разом із нотатками й переліком файлів |
| `POST /{id}/claim` `{takeOver}` | Взяти в роботу. `takeOver: true` забирає звернення в колеги, лише `ADMIN` і `SUPER_ADMIN` |
| `POST /{id}/messages` `{content, internalNote}` | Відповідь або нотатка, яку клієнт не бачить. Потрібен `Idempotency-Key` |
| `POST /{id}/finish` `{outcome, comment}` | `RESOLVED` або `REJECTED`; коментар стає останнім повідомленням клієнту |
| `POST /{id}/messages/{messageId}/attachments` | `multipart/form-data`, поле `file` до 10 MiB, `Idempotency-Key`. Лише до власного повідомлення |
| `GET /{id}/attachments/{attachmentId}` | Файл як `application/octet-stream` |

Пише та завершує лише працівник, якому призначене звернення; інакше — `409`. Відповідати можуть `ADMIN`, `SUPER_ADMIN` і `MANAGER` із `tickets.manage`. Аудит містить ID звернення й дію, без тексту та вмісту файлів. Адреса — `BACKOFFICE_TICKET_ENDPOINT`; URI бек-офісу додайте до `TICKET_BACKOFFICE_CALLERS`.
