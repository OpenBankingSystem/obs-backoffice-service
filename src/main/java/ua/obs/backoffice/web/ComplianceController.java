package ua.obs.backoffice.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.google.protobuf.Timestamp;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.grpc.gateway.ComplianceGateway;
import ua.obs.compliance.api.v1.Case;
import ua.obs.compliance.api.v1.CaseState;
import ua.obs.compliance.api.v1.SanctionsList;

/** Sanctions matches waiting for the bank. Reading is privileged; only the security team decides. */
@RestController
@RequestMapping("/api/backoffice/v1/compliance")
public class ComplianceController {
    public enum State { OPEN, CLEARED, CONFIRMED }
    public enum Decision { CLEARED, CONFIRMED }
    public record DecisionRequest(@NotNull @Positive Long expectedRevision, @NotNull Decision decision, @NotBlank @Size(min = 10, max = 1000) String reason) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PartyView(String role, String name, String country, List<String> identifiers) { }
    public record MatchView(String partyRole, String partyName, String list, String sourceId, String listedName, String kind, String program, List<String> birthDates, String matchedBy, int score) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CaseView(String id, String clientId, String subjectType, String subjectId, State state, long revision, List<PartyView> parties, List<MatchView> matches,
            Instant openedAt, String decidedBy, String reason, Instant decidedAt) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CasePage(List<CaseView> cases, String nextPageToken) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ListView(String code, boolean required, long version, int subjects, Instant obtainedAt, boolean fresh, String lastError) { }
    private final ComplianceGateway gateway;
    private final BusinessAudit audit;
    public ComplianceController(ComplianceGateway gateway, BusinessAudit audit) { this.gateway = gateway; this.audit = audit; }

    @GetMapping("/cases") @PreAuthorize("@businessAuthorization.can(authentication, 'compliance.read')")
    public ResponseEntity<CasePage> cases(@RequestParam(required = false) State state, @RequestParam(required = false) UUID clientId,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size, @RequestParam(required = false) @Size(max = 64) String pageToken) {
        var page = audit.execute("COMPLIANCE_CASES_READ", clientId == null ? "all" : "client:" + clientId,
                () -> gateway.cases(state == null ? CaseState.CASE_STATE_UNSPECIFIED : CaseState.valueOf("CASE_STATE_" + state), clientId, size, pageToken));
        return ok(new CasePage(page.getCasesList().stream().map(ComplianceController::view).toList(), page.getNextPageToken().isEmpty() ? null : page.getNextPageToken()));
    }
    @GetMapping("/cases/{id}") @PreAuthorize("@businessAuthorization.can(authentication, 'compliance.read')")
    public ResponseEntity<CaseView> get(@PathVariable UUID id) { return ok(view(audit.execute("COMPLIANCE_CASE_READ", "case:" + id, () -> gateway.get(id)))); }

    @PostMapping("/cases/{id}/decision") @PreAuthorize("@businessAuthorization.can(authentication, 'compliance.manage')")
    public ResponseEntity<CaseView> decide(@PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
        return ok(view(audit.execute("COMPLIANCE_CASE_DECIDE", "case:" + id + " decision:" + request.decision(),
                () -> gateway.decide(id, request.expectedRevision(), CaseState.valueOf("CASE_STATE_" + request.decision()), request.reason()))));
    }
    @GetMapping("/lists") @PreAuthorize("@businessAuthorization.can(authentication, 'compliance.read')")
    public ResponseEntity<List<ListView>> lists() { return ok(gateway.lists().stream().map(ComplianceController::view).toList()); }

    private static <T> ResponseEntity<T> ok(T body) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body); }
    private static CaseView view(Case value) {
        return new CaseView(value.getId(), value.getClientId(), value.getSubjectType(), value.getSubjectId(), State.valueOf(value.getState().name().substring("CASE_STATE_".length())), value.getRevision(),
                value.getPartiesList().stream().map(party -> new PartyView(party.getRole(), party.getName(), party.hasCountry() ? party.getCountry() : null, List.copyOf(party.getIdentifiersList()))).toList(),
                value.getMatchesList().stream().map(match -> new MatchView(match.getPartyRole(), match.getPartyName(), match.getList(), match.getSourceId(), match.getListedName(), match.getKind(),
                        match.getProgram(), List.copyOf(match.getBirthDatesList()), match.getMatchedBy(), match.getScore())).toList(),
                instant(value.getOpenedAt()), value.hasDecidedBy() ? value.getDecidedBy() : null, value.hasReason() ? value.getReason() : null, value.hasDecidedAt() ? instant(value.getDecidedAt()) : null);
    }
    private static ListView view(SanctionsList list) {
        return new ListView(list.getCode(), list.getRequired(), list.getVersion(), list.getSubjects(), list.hasObtainedAt() ? instant(list.getObtainedAt()) : null, list.getFresh(),
                list.hasLastError() ? list.getLastError() : null);
    }
    private static Instant instant(Timestamp value) { return Instant.ofEpochSecond(value.getSeconds(), value.getNanos()); }
}
