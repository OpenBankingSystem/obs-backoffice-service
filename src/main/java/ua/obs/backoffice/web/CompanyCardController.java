package ua.obs.backoffice.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.http.CardManagementGateway;
import ua.obs.backoffice.web.model.CardModels.*;

@RestController
@RequestMapping("/api/backoffice/v1/companies/{clientId}/cards")
public class CompanyCardController {
    private final CardManagementGateway cards;
    private final BusinessAudit audit;
    public CompanyCardController(CardManagementGateway cards, BusinessAudit audit) { this.cards = cards; this.audit = audit; }
    @GetMapping @PreAuthorize("@businessAuthorization.can(authentication, 'cards.read')")
    public Page list(@PathVariable UUID clientId, @RequestParam(required=false) UUID holderId,
            @RequestParam(defaultValue="50") @Min(1) @Max(100) int pageSize,
            @RequestParam(defaultValue="") @Size(max=4096) String pageToken) {
        return audit.execute("CARDS_LIST", "client:" + clientId, () -> cards.list(clientId, holderId, pageSize, pageToken));
    }
    @GetMapping("/{cardId}") @PreAuthorize("@businessAuthorization.can(authentication, 'cards.read')")
    public Card read(@PathVariable UUID clientId, @PathVariable UUID cardId) {
        return audit.execute("CARD_READ", "card:" + cardId, () -> cards.read(clientId, cardId));
    }
    @GetMapping("/{cardId}/commands/{commandId}") @PreAuthorize("@businessAuthorization.can(authentication, 'cards.read')")
    public Command command(@PathVariable UUID clientId, @PathVariable UUID cardId, @PathVariable UUID commandId) {
        return audit.execute("CARD_COMMAND_READ", "card:" + cardId, () -> cards.command(clientId, cardId, commandId));
    }
    @PostMapping("/issue") @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("@businessAuthorization.can(authentication, 'cards.manage')")
    public Accepted issue(@PathVariable UUID clientId, @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody Issue request) {
        return audit.execute("CARD_ISSUE", "client:" + clientId, () -> cards.issue(clientId, key, request));
    }
    @PostMapping("/{cardId}/commands") @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("@businessAuthorization.can(authentication, 'cards.manage')")
    public Accepted change(@PathVariable UUID clientId, @PathVariable UUID cardId,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Change request) {
        return audit.execute("CARD_CHANGE", "card:" + cardId, () -> cards.change(clientId, cardId, key, request));
    }
}
