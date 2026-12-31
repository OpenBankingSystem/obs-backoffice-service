package ua.obs.backoffice.web;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ua.obs.backoffice.infrastructure.config.AuthDependencyProperties;
import ua.obs.backoffice.infrastructure.config.BusinessHttpProperties;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;

/** Integration inventory for the central office. Configured means an address is set, never a health guarantee. */
@RestController
@RequestMapping("/api/backoffice/v1/integrations")
@PreAuthorize("isAuthenticated()")
public class IntegrationController {
    private final BusinessServicesProperties grpc;
    private final BusinessHttpProperties http;
    private final AuthDependencyProperties auth;
    public IntegrationController(BusinessServicesProperties grpc, BusinessHttpProperties http, AuthDependencyProperties auth) {
        this.grpc = grpc; this.http = http; this.auth = auth;
    }
    public record Integration(String service, String name, String status, boolean configured,
            List<String> apiPaths, String readPermission, String managePermission, String detail) { }
    @GetMapping
    public List<Integration> list() {
        return List.of(
            new Integration("obs-backoffice-auth", "Працівники та вхід", "INTEGRATED", configured(auth.endpoint()),
                List.of("/api/auth", "/api/admin/employees"), null, null, "Керування працівниками, ролями Auth, MFA та сесіями належить окремому Auth API."),
            grpc("corporate", "obs-corporate-service", "Компанії", List.of("/companies"), "corporate.clients", "Реквізити та стани компаній."),
            grpc("profiles", "obs-user-profile-service", "Користувачі", List.of("/customer-users", "/customer-users/{userId}/settings"), "customers.users", "Профілі й налаштування клієнтських користувачів."),
            grpc("identity", "obs-auth-service", "Клієнтські identity", List.of("/customer-users/identities", "/customer-users/{userId}/identity-status"), "customers.users", "Створення identity та блокування клієнтських сесій."),
            grpc("access", "obs-corporate-access-service", "Членства, ролі та права", List.of("/companies/{clientId}/memberships", "/companies/{clientId}/roles", "/corporate-permissions"), "corporate.memberships", "Ролі використовують окремі corporate.roles.read/manage."),
            grpc("account", "obs-account-service", "Рахунки та ліміти", List.of("/companies/{clientId}/accounts", "/companies/{clientId}/account-policy"), "account.limits", "Рахунки читаються, платіжні ліміти змінюються."),
            new Integration("obs-payment-service", "Платежі", "INTEGRATED", grpcConfigured("payment"), List.of("/payments"), "payments.read", null, "Перегляд та історія; підписання й виконання належать платіжному процесу."),
            new Integration("obs-anti-fraud-service", "Антифрод", "INTEGRATED", grpcConfigured("fraud"), List.of("/fraud"), "fraud.read", "fraud.manage", "Зміни виконує лише SECURITY."),
            new Integration("obs-compliance-service", "Перевірка на санкції", "INTEGRATED", grpcConfigured("compliance"), List.of("/compliance/cases", "/compliance/lists"), "compliance.read", "compliance.manage", "Рішення щодо збігів ухвалює лише SECURITY."),
            grpc("acquiring", "obs-acquiring-service", "Еквайринг", List.of("/acquiring/merchants"), "acquiring", "Заявки компаній на приймання карток, тариф і стан магазинів"),
            grpc("ticket", "obs-ticket-service", "Звернення", List.of("/tickets"), "tickets", "Листування з клієнтами, внутрішні нотатки та файли. Групи й теми налаштовує власник."),
            grpc("template", "obs-template-service", "Тексти повідомлень і документів", List.of("/text-templates"), "templates", "Публікує не автор останньої зміни."),
            new Integration("obs-audit-service", "Центральний аудит", "INTEGRATED", grpcConfigured("audit"), List.of("/audit/events/search", "/audit/events/aggregate"), null, null, "Пошук та агрегації для SUPER_ADMIN, SECURITY, REGULATOR."),
            new Integration("obs-report-service", "Звіти", "INTEGRATED", grpcConfigured("report"),
                    List.of("/reports/activity", "/reports/activity.csv", "/reports/operations", "/reports/operations.csv", "/reports/reviews", "/reports/reviews.csv"), "reports.activity.read", null,
                    "Активність користувачів і проходження операцій і робота банку, експорт CSV. Для активності менеджеру потрібен дозвіл і доступ до конкретної компанії або користувача, для операцій — payments.read."),
            grpc("onboarding", "obs-onboarding-service", "Onboarding та міграції", List.of("/companies/{clientId}/onboarding", "/onboarding/{id}", "/company-migrations"), "onboarding", "Початок, перегляд і відновлення процесів."),
            rest("cards", "obs-card-management-service", "Картки", List.of("/companies/{clientId}/cards"), "Картки, випуск, команди та стан виконання."),
            rest("payroll", "obs-payroll-service", "Зарплатні проєкти", List.of("/companies/{clientId}/payroll/projects"), "Проєкти, працівники, звіти, розрахунки та платіжні завдання."),
            missing("obs-statement-service", "Виписки та операції", "Наявний API перевіряє клієнтський контекст; потрібен окремий bank reader API."),
            missing("obs-esign-service", "Електронні підписи", "Підписання вимагає клієнтський контекст; потрібен окремий API перегляду та керування для працівників."),
            grpc("matrix", "obs-signature-matrix-service", "Матриці підписантів", List.of("/companies/{clientId}/signature-matrix"), "corporate.memberships", "Стан матриці та її скидання за погодженням другого працівника; підписантів обирає компанія."),
            missing("obs-notification-service", "Сповіщення", "Наявні delivery ingress та персональні inbox не надають глобального адміністрування."),
            missing("obs-rule-service", "Правила міграції", "Версія правил задається в onboarding; окремого каталогу й API редагування немає."),
            infrastructure("obs-mfa-service", "MFA", "Фактори клієнтів обслуговує Auth; MFA працівників належить Backoffice Auth."),
            infrastructure("obs-realtime-service", "Realtime", "Доставка подій та клієнтські з'єднання; окремого адміністративного API немає."),
            infrastructure("obs-api-gateway", "API Gateway", "Маршрути та TLS задаються конфігурацією gateway."),
            infrastructure("obs-messaging", "Messaging", "Kafka inbox/outbox є транспортною бібліотекою, а не окремим API керування.")
        );
    }
    private Integration grpc(String key, String service, String name, List<String> paths, String permission, String detail) {
        return new Integration(service, name, "INTEGRATED", grpcConfigured(key), paths, permission + ".read", permission + ".manage", detail);
    }
    private Integration rest(String key, String service, String name, List<String> paths, String detail) {
        return new Integration(service, name, "INTEGRATED", configured(http.endpoints().get(key)), paths, key + ".read", key + ".manage", detail);
    }
    private boolean grpcConfigured(String key) { return configured(grpc.endpoints().get(key)); }
    private static boolean configured(String value) { return value != null && !value.isBlank(); }
    private static Integration missing(String service, String name, String detail) { return new Integration(service, name, "CONTRACT_REQUIRED", false, List.of(), null, null, detail); }
    private static Integration infrastructure(String service, String name, String detail) { return new Integration(service, name, "INFRASTRUCTURE", false, List.of(), null, null, detail); }
}
