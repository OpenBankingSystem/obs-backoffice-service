package ua.obs.backoffice.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.google.protobuf.Timestamp;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import ua.obs.antifraud.api.v1.*;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.backoffice.infrastructure.grpc.gateway.FraudControlGateway;

@WebMvcTest(FraudController.class)
@Import(PaymentBackofficeControllerTest.MethodSecurity.class)
class FraudControllerTest {
    @org.springframework.test.context.bean.override.mockito.MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;
    static final String API = "/api/backoffice/v1/fraud";
    static final UUID BLOCK = UUID.fromString("01991df1-1000-7000-8000-0000000000b1");
    static final UUID ASSESSMENT = UUID.fromString("01991df1-1000-7000-8000-0000000000a1");
    static final String IBAN = "UA213223130000026007233566001";
    @Autowired MockMvc mvc;
    @MockitoBean FraudControlGateway gateway;
    @MockitoBean BusinessAudit audit;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;

    @BeforeEach void setup() {
        when(audit.execute(anyString(), anyString(), any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(2)).get());
        doAnswer(call -> { ((Runnable) call.getArgument(2)).run(); return null; }).when(audit).run(anyString(), anyString(), any());
        var block = RiskBlock.newBuilder().setBlockId(BLOCK.toString()).setEffect(BlockEffect.BLOCK_EFFECT_DENY)
                .setStatus(BlockStatus.BLOCK_STATUS_ACTIVE).setCaseReference("FRAUD-1").setPlacedByPolicy("CONFIRMED_FRAUD")
                .setCounterparty(CounterpartyHint.newBuilder().setKind(CounterpartyKind.COUNTERPARTY_KIND_ACCOUNT).setHint("UA…6001"))
                .setPlacedAt(Timestamp.newBuilder().setSeconds(1_800_000_000)).setExpiresAt(Timestamp.newBuilder().setSeconds(1_800_086_400)).build();
        when(gateway.listBlocks(any(), any(), any(), anyBoolean(), anyInt(), anyString()))
                .thenReturn(ListBlocksResponse.newBuilder().addBlocks(block).setNextPageToken(BLOCK.toString()).build());
        when(gateway.placeBlock(anyString(), any())).thenReturn(block);
        when(gateway.liftBlock(any(), anyString())).thenReturn(block);
        var review = PaymentReview.newBuilder().setAssessmentId(ASSESSMENT.toString()).setPaymentRevision(9007199254740993L)
                .setAmountMinor(2_500_000).setCurrency("UAH").setStatus(ReviewStatus.REVIEW_STATUS_PENDING).setNewBeneficiary(true)
                .addSignals("NEW_BENEFICIARY_AFTER_SECURITY_CHANGE:HOLD")
                .setBeneficiaryAccount(CounterpartyHint.newBuilder().setKind(CounterpartyKind.COUNTERPARTY_KIND_ACCOUNT).setHint("UA…3210")).build();
        when(gateway.listReviews(anyBoolean(), anyInt(), anyString())).thenReturn(ListPaymentReviewsResponse.newBuilder().addReviews(review).build());
        when(gateway.resolveReview(any(), any(), any(), anyString())).thenReturn(review.toBuilder().setStatus(ReviewStatus.REVIEW_STATUS_RELEASED)
                .setOutcome(ReviewOutcome.REVIEW_OUTCOME_RELEASE).setLabel(AssessmentLabel.ASSESSMENT_LABEL_LEGITIMATE).build());
    }

    @Test void privilegedReadersSeeBlocksAndTheReviewQueueInCanonicalJson() throws Exception {
        for (String role : List.of("ADMIN", "SUPER_ADMIN", "SECURITY", "REGULATOR")) {
            var actor = authentication(PaymentBackofficeControllerTest.actor(role));
            mvc.perform(get(API + "/blocks").with(actor)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.blocks[0].effect").value("BLOCK_EFFECT_DENY"))
                    .andExpect(jsonPath("$.blocks[0].status").value("BLOCK_STATUS_ACTIVE"))
                    .andExpect(jsonPath("$.blocks[0].counterparty.kind").value("COUNTERPARTY_KIND_ACCOUNT"))
                    .andExpect(jsonPath("$.blocks[0].counterparty.hint").value("UA…6001"))
                    .andExpect(jsonPath("$.blocks[0].placedByPolicy").value("CONFIRMED_FRAUD"))
                    .andExpect(jsonPath("$.blocks[0].userId").doesNotExist())
                    .andExpect(jsonPath("$.nextPageToken").value(BLOCK.toString()));
            mvc.perform(get(API + "/payment-reviews").with(actor)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.reviews[0].paymentRevision").value("9007199254740993"))
                    .andExpect(jsonPath("$.reviews[0].amountMinor").value("2500000"))
                    .andExpect(jsonPath("$.reviews[0].status").value("REVIEW_STATUS_PENDING"))
                    .andExpect(jsonPath("$.reviews[0].signals[0]").value("NEW_BENEFICIARY_AFTER_SECURITY_CHANGE:HOLD"))
                    .andExpect(jsonPath("$.reviews[0].outcome").doesNotExist());
        }
        mvc.perform(get(API + "/blocks").with(authentication(PaymentBackofficeControllerTest.actor("MANAGER")))).andExpect(status().isForbidden());
        verify(gateway, times(4)).listBlocks(null, null, null, false, 50, "");
    }

    @Test void onlyTheSecurityTeamPlacesLiftsResolvesAndLabels() throws Exception {
        String place = "{\"subject\":{\"userId\":\"01900000-0000-7000-8000-000000000001\"},\"effect\":\"BLOCK_EFFECT_DENY\","
                + "\"expiresAt\":\"2026-10-11T00:00:00Z\",\"caseReference\":\"FRAUD-1\"}";
        for (String role : List.of("ADMIN", "SUPER_ADMIN", "REGULATOR", "MANAGER")) {
            var actor = authentication(PaymentBackofficeControllerTest.actor(role));
            mvc.perform(post(API + "/blocks").with(actor).with(csrf()).header("Idempotency-Key", "k1").contentType(MediaType.APPLICATION_JSON)
                    .content(place)).andExpect(status().isForbidden());
            mvc.perform(post(API + "/blocks/{id}/lift", BLOCK).with(actor).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"caseReference\":\"FRAUD-1\"}")).andExpect(status().isForbidden());
            mvc.perform(post(API + "/payment-reviews/{id}/resolution", ASSESSMENT).with(actor).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"outcome\":\"REVIEW_OUTCOME_RELEASE\",\"label\":\"ASSESSMENT_LABEL_LEGITIMATE\",\"caseReference\":\"R-1\"}"))
                    .andExpect(status().isForbidden());
        }
        verify(gateway, never()).placeBlock(anyString(), any());
        verify(gateway, never()).liftBlock(any(), anyString());
        verify(gateway, never()).resolveReview(any(), any(), any(), anyString());

        var security = authentication(PaymentBackofficeControllerTest.actor("SECURITY"));
        mvc.perform(post(API + "/blocks").with(security).with(csrf()).header("Idempotency-Key", "k1").contentType(MediaType.APPLICATION_JSON)
                .content(place)).andExpect(status().isCreated()).andExpect(jsonPath("$.blockId").value(BLOCK.toString()));
        mvc.perform(post(API + "/blocks/{id}/lift", BLOCK).with(security).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"caseReference\":\"FRAUD-1-closed\"}")).andExpect(status().isOk());
        mvc.perform(post(API + "/payment-reviews/{id}/resolution", ASSESSMENT).with(security).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"outcome\":\"REVIEW_OUTCOME_RELEASE\",\"label\":\"ASSESSMENT_LABEL_LEGITIMATE\",\"caseReference\":\"R-1\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVIEW_STATUS_RELEASED"))
                .andExpect(jsonPath("$.outcome").value("REVIEW_OUTCOME_RELEASE"));
        mvc.perform(post(API + "/authentication-decisions/{id}/labels", ASSESSMENT).with(security).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"ASSESSMENT_LABEL_CONFIRMED_FRAUD\",\"caseReference\":\"ATO-1\"}"))
                .andExpect(status().isNoContent());
        verify(gateway).resolveReview(ASSESSMENT, ReviewOutcome.REVIEW_OUTCOME_RELEASE, AssessmentLabel.ASSESSMENT_LABEL_LEGITIMATE, "R-1");
        verify(gateway).labelDecision(ASSESSMENT, AssessmentLabel.ASSESSMENT_LABEL_CONFIRMED_FRAUD, "ATO-1");
    }

    @Test void watchlistNumbersTravelOnlyInBodiesAndNeverReachTheAuditTrail() throws Exception {
        var security = authentication(PaymentBackofficeControllerTest.actor("SECURITY"));
        String watch = "{\"subject\":{\"counterparty\":{\"kind\":\"COUNTERPARTY_KIND_ACCOUNT\",\"value\":\"" + IBAN + "\"}},"
                + "\"effect\":\"BLOCK_EFFECT_STEP_UP\",\"expiresAt\":\"2026-10-11T00:00:00Z\",\"caseReference\":\"MULE-1\"}";
        mvc.perform(post(API + "/blocks").with(security).with(csrf()).header("Idempotency-Key", "watch-1").contentType(MediaType.APPLICATION_JSON)
                .content(watch)).andExpect(status().isCreated());
        var placed = ArgumentCaptor.forClass(PlaceBlockRequest.class);
        verify(gateway).placeBlock(eq("watch-1"), placed.capture());
        assertThat(placed.getValue().getCounterparty().getValue()).isEqualTo(IBAN);
        assertThat(placed.getValue().getEffect()).isEqualTo(BlockEffect.BLOCK_EFFECT_STEP_UP);

        mvc.perform(post(API + "/blocks/search").with(security).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"counterparty\":{\"kind\":\"COUNTERPARTY_KIND_ACCOUNT\",\"value\":\"" + IBAN + "\"}}")).andExpect(status().isOk());
        var resources = ArgumentCaptor.forClass(String.class);
        verify(audit, atLeastOnce()).execute(anyString(), resources.capture(), any());
        assertThat(resources.getAllValues()).allSatisfy(resource -> assertThat(resource).doesNotContain("26007233566001"));
    }

    @Test void rejectsAmbiguousSubjectsShortEnumNamesUnknownFieldsAndMissingKeys() throws Exception {
        var security = authentication(PaymentBackofficeControllerTest.actor("SECURITY"));
        for (String body : List.of(
                "{\"subject\":{\"userId\":\"01900000-0000-7000-8000-000000000001\",\"network\":\"10.1.0.0/16\"},\"effect\":\"BLOCK_EFFECT_DENY\","
                        + "\"expiresAt\":\"2026-10-11T00:00:00Z\",\"caseReference\":\"F\"}",
                "{\"subject\":{},\"effect\":\"BLOCK_EFFECT_DENY\",\"expiresAt\":\"2026-10-11T00:00:00Z\",\"caseReference\":\"F\"}",
                "{\"subject\":{\"network\":\"10.1.0.0/16\"},\"effect\":\"DENY\",\"expiresAt\":\"2026-10-11T00:00:00Z\",\"caseReference\":\"F\"}",
                "{\"subject\":{\"network\":\"10.1.0.0/16\"},\"effect\":\"BLOCK_EFFECT_DENY\",\"expiresAt\":\"2026-10-11T00:00:00Z\","
                        + "\"caseReference\":\"F\",\"employeeId\":\"x\"}"))
            mvc.perform(post(API + "/blocks").with(security).with(csrf()).header("Idempotency-Key", "k").contentType(MediaType.APPLICATION_JSON)
                    .content(body)).andExpect(status().isBadRequest());
        mvc.perform(post(API + "/blocks").with(security).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"subject\":{\"network\":\"10.1.0.0/16\"},\"effect\":\"BLOCK_EFFECT_DENY\",\"expiresAt\":\"2026-10-11T00:00:00Z\","
                        + "\"caseReference\":\"F\"}")).andExpect(status().isBadRequest());
        mvc.perform(get(API + "/payment-reviews?pageSize=101").with(security)).andExpect(status().isBadRequest());
        verify(gateway, never()).placeBlock(anyString(), any());
    }
}
