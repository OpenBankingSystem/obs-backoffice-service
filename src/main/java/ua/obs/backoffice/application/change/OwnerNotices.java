package ua.obs.backoffice.application.change;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import ua.obs.access.api.v1.MembershipStatus;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.backoffice.infrastructure.grpc.gateway.MembershipManagementGateway;
import ua.obs.notification.api.v1.CreateNotificationRequest;
import ua.obs.notification.api.v1.NotificationServiceGrpc;
import ua.obs.notification.api.v1.NotificationType;
import ua.obs.notification.api.v1.Realm;

/** Tells the owners of a company what the bank changed. A lost notice is audited but never undoes the change. */
@Component
class OwnerNotices {
    private static final Logger log = LoggerFactory.getLogger(OwnerNotices.class);
    private static final int MAX_PAGES = 20;
    private final MembershipManagementGateway memberships;
    private final BusinessGrpcClients clients;
    private final AuditTrail audit;

    OwnerNotices(MembershipManagementGateway memberships, BusinessGrpcClients clients, AuditTrail audit) {
        this.memberships = memberships;
        this.clients = clients;
        this.audit = audit;
    }

    List<String> of(String company) {
        if (company == null) return List.of();
        try {
            var owners = new ArrayList<String>();
            String token = "";
            for (int page = 0; page < MAX_PAGES; page++) {
                var result = memberships.list(company, "", 100, token);
                result.getMembershipsList().stream().filter(member -> member.getStatus() == MembershipStatus.MEMBERSHIP_STATUS_ACTIVE
                        && member.getPolicy().getRolesList().contains("OWNER")).forEach(member -> owners.add(member.getUserId()));
                token = result.getNextPageToken();
                if (token.isEmpty()) break;
            }
            return owners;
        } catch (RuntimeException failure) {
            failed("company:" + company, failure);
            return List.of();
        }
    }

    void send(List<String> owners, ChangeKind kind, String key) {
        for (String owner : owners) {
            var request = CreateNotificationRequest.newBuilder().setIdempotencyKey(key + ":" + owner).setRecipientId(owner)
                    .setRealm(Realm.CLIENT).setType(NotificationType.IMPORTANT).setTitle("Банк змінив доступ до вашої компанії")
                    .setBody(text(kind) + " Якщо ви не очікували цієї зміни, негайно зверніться до банку.").build();
            try {
                clients.invoke("notification", channel -> NotificationServiceGrpc.newBlockingStub(channel).createNotification(request));
            } catch (RuntimeException failure) { failed("customer-user:" + owner, failure); }
        }
    }

    private void failed(String resource, RuntimeException failure) {
        log.warn("Company owners could not be notified: {}", failure.getClass().getSimpleName());
        audit.record(BusinessRequestContext.employeeId().toString(), null, "OWNER_NOTICE", "FAILED", "resource=" + resource);
    }

    private static String text(ChangeKind kind) {
        return switch (kind) {
            case MEMBERSHIP_GRANT, ONBOARDING_BEGIN, COMPANY_MIGRATION_BEGIN -> "Банк надав доступ новому користувачу.";
            case MEMBERSHIP_REPLACE -> "Банк змінив права користувача.";
            case ROLE_CREATE, ROLE_REPLACE -> "Банк змінив дозволи корпоративної ролі.";
            case ACCOUNT_POLICY_REPLACE -> "Банк змінив платіжні ліміти.";
            case SIGNATURE_MATRIX_RESET -> "Банк скинув правила підписання. Документи не можна підписати, доки компанія не налаштує їх знову.";
        };
    }
}
