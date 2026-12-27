package ua.obs.backoffice.web;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.google.protobuf.Timestamp;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import ua.obs.audit.api.v1.*;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.backoffice.infrastructure.grpc.gateway.AuditQueryGateway;

@WebMvcTest(AuditQueryController.class)
@Import(PaymentBackofficeControllerTest.MethodSecurity.class)
class AuditQueryControllerTest {
    private static final String API = "/api/backoffice/v1/audit/events";
    private static final String FILTER = "\"filter\":{\"occurredFrom\":\"2026-10-01T00:00:00Z\",\"occurredTo\":\"2026-10-10T00:00:00Z\"}";
    @Autowired MockMvc mvc;
    @MockitoBean AuditQueryGateway queries;
    @MockitoBean BusinessAudit audit;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;

    @BeforeEach void setup() {
        when(audit.execute(anyString(), anyString(), any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(2)).get());
        var at = Timestamp.newBuilder().setSeconds(1_800_000_000).setNanos(123_456_000).build();
        var event = AuditEvent.newBuilder().setSchemaVersion(1).setEventId("01991df1-1000-7000-8000-000000000001")
                .setOccurredAt(at).setSource("obs-payment-service").setAction("PAYMENT_CREATED")
                .setOperation(AuditOperation.AUDIT_OPERATION_CREATE).setOutcome(AuditOutcome.AUDIT_OUTCOME_SUCCESS)
                .setActor(AuditActor.newBuilder().setType(AuditActorType.AUDIT_ACTOR_TYPE_EMPLOYEE).setId(PaymentBackofficeControllerTest.EMPLOYEE.toString()))
                .setAccess(AuditAccess.newBuilder().setChannel(AuditChannel.AUDIT_CHANNEL_BACKOFFICE))
                .setResource(AuditResource.newBuilder().setType("PAYMENT").setId("opaque-id").setRevision(9007199254740993L))
                .putAttributes("revision", "4").build();
        when(queries.search(any(), any(), any())).thenReturn(AuditEventPage.newBuilder().setTier(AuditStorageTier.AUDIT_STORAGE_TIER_HOT)
                .addEvents(RecordedAuditEvent.newBuilder().setEvent(event).setReceivedAt(at)).setNextPageToken("opaque_token").build());
        when(queries.aggregate(any(), any(), any())).thenReturn(AuditAggregation.newBuilder().setTier(AuditStorageTier.AUDIT_STORAGE_TIER_COLD)
                .setTruncated(true).addBuckets(AuditAggregateBucket.newBuilder().addKeys("PAYMENT_CREATED").setEvents(9007199254740993L)
                        .setDistinctActors(9007199254740995L).setFirstOccurredAt(at).setLastOccurredAt(at)).build());
    }

    @Test void exactThreePrivilegedRolesReceiveExplicitJsonWithWarehouseTierAndPreciseCounters() throws Exception {
        for (String role : List.of("SUPER_ADMIN", "SECURITY", "REGULATOR")) {
            var actor = authentication(PaymentBackofficeControllerTest.actor(role));
            mvc.perform(post(API + "/search").with(actor).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{" + FILTER + "}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.tier").value("AUDIT_STORAGE_TIER_HOT"))
                    .andExpect(jsonPath("$.nextPageToken").value("opaque_token"))
                    .andExpect(jsonPath("$.events[0].event.action").value("PAYMENT_CREATED"))
                    .andExpect(jsonPath("$.events[0].event.actor.type").value("AUDIT_ACTOR_TYPE_EMPLOYEE"))
                    .andExpect(jsonPath("$.events[0].event.resource.revision").value("9007199254740993"))
                    .andExpect(jsonPath("$.events[0].event.reasonCode").doesNotExist())
                    .andExpect(jsonPath("$.events[0].event.actor.profileId").doesNotExist())
                    .andExpect(jsonPath("$.events[0].event.access.sessionId").doesNotExist())
                    .andExpect(jsonPath("$.events[0].event.unknownFields").doesNotExist());
            mvc.perform(post(API + "/aggregate").with(actor).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                            .content("{" + FILTER + ",\"groupBy\":[\"AUDIT_GROUP_BY_ACTION\"]}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.tier").value("AUDIT_STORAGE_TIER_COLD"))
                    .andExpect(jsonPath("$.truncated").value(true))
                    .andExpect(jsonPath("$.buckets[0].keys[0]").value("PAYMENT_CREATED"))
                    .andExpect(jsonPath("$.buckets[0].events").value("9007199254740993"))
                    .andExpect(jsonPath("$.buckets[0].distinctActors").value("9007199254740995"));
        }
        verify(audit, times(3)).execute(eq("AUDIT_EVENTS_SEARCH"), eq("audit:events"), any());
        verify(audit, times(3)).execute(eq("AUDIT_EVENTS_AGGREGATE"), eq("audit:events"), any());
    }

    @Test void adminAndManagerRemainForbiddenEvenWithManagerPermissionGrants() throws Exception {
        when(grants.existsByEmployeeIdAndPermissionCode(any(), anyString())).thenReturn(true);
        for (String role : List.of("ADMIN", "MANAGER")) {
            var actor = authentication(PaymentBackofficeControllerTest.actor(role));
            mvc.perform(post(API + "/search").with(actor).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{" + FILTER + "}")).andExpect(status().isForbidden());
            mvc.perform(post(API + "/aggregate").with(actor).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{" + FILTER + ",\"groupBy\":[\"AUDIT_GROUP_BY_DAY\"]}")).andExpect(status().isForbidden());
        }
        verifyNoInteractions(queries, audit, grants);
    }

    @Test void rejectsSubmittedEmployeeUnknownAndUnspecifiedEnumsAndMalformedBoundsBeforeGateway() throws Exception {
        var actor = authentication(PaymentBackofficeControllerTest.actor("SECURITY"));
        for (String body : List.of("{}", "{\"filter\":{\"occurredFrom\":\"2026-10-01T00:00:00Z\"}}",
                "{" + FILTER + ",\"size\":201}", "{" + FILTER + ",\"size\":0}",
                "{" + FILTER + ",\"employeeId\":\"spoof\"}",
                "{\"filter\":{\"occurredFrom\":\"invalid\",\"occurredTo\":\"2026-10-10T00:00:00Z\"}}",
                "{\"filter\":{\"occurredFrom\":\"2026-10-01T00:00:00Z\",\"occurredTo\":\"2026-10-10T00:00:00Z\",\"actorType\":\"EMPLOYEE\"}}",
                "{\"filter\":{\"occurredFrom\":\"2026-10-01T00:00:00Z\",\"occurredTo\":\"2026-10-10T00:00:00Z\",\"operations\":[\"AUDIT_OPERATION_UNSPECIFIED\"]}}"))
            mvc.perform(post(API + "/search").with(actor).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(body)).andExpect(status().isBadRequest());
        for (String fields : List.of("\"groupBy\":[]", "\"groupBy\":[null]", "\"groupBy\":[\"DAY\"]",
                "\"groupBy\":[\"AUDIT_GROUP_BY_UNSPECIFIED\"]", "\"groupBy\":[\"AUDIT_GROUP_BY_DAY\"],\"limit\":1001"))
            mvc.perform(post(API + "/aggregate").with(actor).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{" + FILTER + "," + fields + "}")).andExpect(status().isBadRequest());
        verifyNoInteractions(queries, audit);
    }
}
