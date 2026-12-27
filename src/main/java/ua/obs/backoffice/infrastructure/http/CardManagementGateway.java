package ua.obs.backoffice.infrastructure.http;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.stereotype.Component;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.web.model.CardModels.*;

@Component
public class CardManagementGateway {
    private final BusinessHttpClients clients;
    public CardManagementGateway(BusinessHttpClients clients) { this.clients = clients; }
    public Page list(UUID clientId, UUID holderId, int size, String token) {
        if (size < 1 || size > 100 || token == null || token.length() > 4096) throw invalid();
        String query = "?pageSize=" + size + "&pageToken=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        if (holderId != null) query += "&holderId=" + holderId;
        return clients.get("cards", path(clientId) + query, Page.class);
    }
    public Card read(UUID clientId, UUID cardId) { return clients.get("cards", path(clientId) + "/" + cardId, Card.class); }
    public Command command(UUID clientId, UUID cardId, UUID commandId) {
        return clients.get("cards", path(clientId) + "/" + cardId + "/commands/" + commandId, Command.class);
    }
    public Accepted issue(UUID clientId, String key, Issue request) {
        return clients.write("cards", "POST", path(clientId) + "/issue", key, request, Accepted.class);
    }
    public Accepted change(UUID clientId, UUID cardId, String key, Change request) {
        if (request == null || request.action() == null || request.expectedRevision() == null
                || request.expectedRevision() < 0
                || (request.controls() != null) != (request.action() == Action.UPDATE_CONTROLS)
                || (request.limits() != null) != (request.action() == Action.UPDATE_LIMITS)
                || (request.wallet() != null) != request.action().name().endsWith("WALLET")) throw invalid();
        if (request.limits() != null && (request.limits().stream().anyMatch(limit -> limit == null)
                || request.limits().stream().map(limit -> limit.category() + ":" + limit.period() + ":" + limit.currency())
                    .distinct().count() != request.limits().size())) throw invalid();
        return clients.write("cards", "POST", path(clientId) + "/" + cardId + "/commands", key, request, Accepted.class);
    }
    private static String path(UUID clientId) { return "/internal/v1/clients/" + clientId + "/cards"; }
    private static BackofficeProblem invalid() { return new BackofficeProblem(400, "INVALID_CARD_REQUEST"); }
}
