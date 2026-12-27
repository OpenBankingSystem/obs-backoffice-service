package ua.obs.backoffice.infrastructure.http;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.web.model.CardModels.*;

/** Verifies the owner request shape; production mTLS and employee key scoping are covered by BusinessHttpClientsTest. */
class CardManagementGatewayTest {
    static final UUID CLIENT = UUID.fromString("019d0100-0000-7000-8000-000000000001");
    static final UUID CARD = UUID.fromString("019d0100-0000-7000-8000-000000000002");
    static final UUID HOLDER = UUID.fromString("019d0100-0000-7000-8000-000000000003");
    static final UUID ACCOUNT = UUID.fromString("019d0100-0000-7000-8000-000000000004");
    static final UUID COMMAND = UUID.fromString("019d0100-0000-7000-8000-000000000005");
    static final String BASE = "/internal/v1/clients/" + CLIENT + "/cards";
    BusinessHttpClients clients;
    CardManagementGateway gateway;

    @BeforeEach void configure() { clients = mock(BusinessHttpClients.class); gateway = new CardManagementGateway(clients); }

    @Test void routesAllReadsToTheCompanyOwnerAndEncodesOpaqueCursorAsOneQueryValue() {
        var page = new Page(List.of(card()), "next-cursor");
        when(clients.get(eq("cards"), anyString(), eq(Page.class))).thenReturn(page);
        when(clients.get(eq("cards"), anyString(), eq(Card.class))).thenReturn(card());
        when(clients.get(eq("cards"), anyString(), eq(Command.class))).thenReturn(command());
        assertThat(gateway.list(CLIENT, HOLDER, 25, "opaque+cursor/with&equals=")).isSameAs(page);
        verify(clients).get("cards", BASE + "?pageSize=25&pageToken=opaque%2Bcursor%2Fwith%26equals%3D&holderId=" + HOLDER, Page.class);
        assertThat(gateway.read(CLIENT, CARD).id()).isEqualTo(CARD);
        assertThat(gateway.command(CLIENT, CARD, COMMAND).cardId()).isEqualTo(CARD);
        verify(clients).get("cards", BASE + "/" + CARD, Card.class);
        verify(clients).get("cards", BASE + "/" + CARD + "/commands/" + COMMAND, Command.class);
    }

    @Test void issuanceUsesTypedOwnerBodyAndRawKeyOnlyAtTheTransportScopingBoundary() {
        var request = new Issue(HOLDER, ACCOUNT, "BANK", "CORPORATE-VISA", Form.PHYSICAL, "IVAN PETRENKO");
        var accepted = new Accepted(card(), command());
        when(clients.write("cards", "POST", BASE + "/issue", "stable-issue-key", request, Accepted.class)).thenReturn(accepted);
        assertThat(gateway.issue(CLIENT, "stable-issue-key", request)).isSameAs(accepted);
        verify(clients).write("cards", "POST", BASE + "/issue", "stable-issue-key", request, Accepted.class);
        var json = JsonMapper.builder().build().readTree(JsonMapper.builder().build().writeValueAsBytes(request));
        assertThat(json.get("holderId").asString()).isEqualTo(HOLDER.toString());
        assertThat(json.get("accountId").asString()).isEqualTo(ACCOUNT.toString());
        assertThat(json.get("form").asString()).isEqualTo("PHYSICAL");
        for (String prohibited : List.of("employeeId", "actorEmployeeId", "clientId", "cardId", "pan", "cvv", "bankResult"))
            assertThat(json.has(prohibited)).isFalse();
    }

    @Test void preservesExactRevisionAndMinorAmountsAndDoesNotInventBankCompletion() {
        var limits = List.of(new Limit("TOTAL", "MONTH", "UAH", 9007199254740993L, 12));
        var request = new Change(9007199254740995L, Action.UPDATE_LIMITS, "approved", null, limits, null);
        gateway.change(CLIENT, CARD, "change-key", request);
        verify(clients).write("cards", "POST", BASE + "/" + CARD + "/commands", "change-key", request, Accepted.class);
        var json = JsonMapper.builder().build().writeValueAsString(request);
        assertThat(json).contains("\"expectedRevision\":\"9007199254740995\"", "\"amountMinor\":\"9007199254740993\"")
                .doesNotContain("bankResult", "bankCardId", "employeeId", "clientId", "cardId");
        assertThat(request.expectedRevision()).isEqualTo(9007199254740995L);
        assertThat(request.limits().getFirst().amountMinor()).isEqualTo(9007199254740993L);
    }

    @Test void invalidPagingAndContradictoryActionPayloadNeverReachTransport() {
        for (int size : List.of(0, 101)) invalid(() -> gateway.list(CLIENT, null, size, ""));
        invalid(() -> gateway.list(CLIENT, null, 10, null));
        invalid(() -> gateway.list(CLIENT, null, 10, "x".repeat(4097)));
        var controls = new Controls(true, false, true);
        var limit = new Limit("TOTAL", "MONTH", "UAH", 100L, null);
        for (Change request : Arrays.asList(null,
                new Change(null, Action.SUSPEND, null, null, null, null),
                new Change(-1L, Action.SUSPEND, null, null, null, null),
                new Change(1L, null, null, null, null, null),
                new Change(1L, Action.SUSPEND, null, controls, null, null),
                new Change(1L, Action.UPDATE_CONTROLS, null, null, null, null),
                new Change(1L, Action.UPDATE_LIMITS, null, null, null, null),
                new Change(1L, Action.UPDATE_LIMITS, null, null, Arrays.asList(limit, null), null),
                new Change(1L, Action.UPDATE_LIMITS, null, null, List.of(limit, limit), null),
                new Change(1L, Action.PROVISION_WALLET, null, null, null, null)))
            invalid(() -> gateway.change(CLIENT, CARD, "key", request));
        verifyNoInteractions(clients);
    }

    @Test void allApprovedControlAndWalletPayloadsPassUnchangedToTheOwner() {
        var controls = new Change(0L, Action.UPDATE_CONTROLS, null, new Controls(false, false, true), null, null);
        gateway.change(CLIENT, CARD, "controls", controls);
        verify(clients).write("cards", "POST", BASE + "/" + CARD + "/commands", "controls", controls, Accepted.class);
        for (Action action : List.of(Action.PROVISION_WALLET, Action.SUSPEND_WALLET, Action.RESUME_WALLET, Action.REMOVE_WALLET)) {
            var request = new Change(1L, action, null, null, null, new Wallet("APPLE_PAY", "device:001"));
            gateway.change(CLIENT, CARD, action.name(), request);
            verify(clients).write("cards", "POST", BASE + "/" + CARD + "/commands", action.name(), request, Accepted.class);
        }
    }

    private static void invalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BackofficeProblem.class, problem -> {
            assertThat(problem.httpStatus()).isEqualTo(400); assertThat(problem.code()).isEqualTo("INVALID_CARD_REQUEST");
        });
    }
    static Card card() { return new Card(CARD, HOLDER, ACCOUNT, "BANK", "CORPORATE-VISA", "PHYSICAL", "IVAN PETRENKO",
            "411111******1111", YearMonth.of(2030, 1), null, "ACTIVE", new Controls(false, false, true),
            List.of(new Limit("TOTAL", "MONTH", "UAH", 9007199254740993L, null)), List.of(), null,
            9007199254740995L, Instant.parse("2026-10-01T00:00:00Z"), Instant.parse("2026-10-01T00:00:00Z")); }
    static Command command() { return new Command(COMMAND, CARD, "SUSPEND", "PENDING", null, null, 0, Instant.now(), Instant.now()); }
}
