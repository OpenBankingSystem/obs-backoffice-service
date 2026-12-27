package ua.obs.backoffice.web;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.google.protobuf.Timestamp;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.acquiring.api.v1.*;
import ua.obs.backoffice.infrastructure.grpc.gateway.AcquiringGateway;

@WebMvcTest(AcquiringController.class)
@Import({PaymentBackofficeControllerTest.MethodSecurity.class, BusinessAudit.class})
class AcquiringControllerTest {
    private static final String API = "/api/backoffice/v1/acquiring/merchants";
    private static final UUID SHOP = UUID.fromString("019d0100-0000-7000-8000-000000000001");
    private static final String APPROVAL = "{\"expectedRevision\":3,\"rateBasisPoints\":150,\"fixedFeeMinor\":0,\"processingMerchantId\":\"M-1\"}";
    @Autowired MockMvc mvc;
    @MockitoBean AcquiringGateway gateway;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;

    @Test void administratorsDecideAndEveryStepIsAudited() throws Exception {
        when(gateway.approve(any(), anyLong(), anyInt(), anyLong(), any())).thenReturn(shop(MerchantState.MERCHANT_STATE_ACTIVE).setTariff(Tariff.newBuilder().setRateBasisPoints(150)).build());
        for (var role : List.of("SECURITY", "REGULATOR", "MANAGER")) mvc.perform(as(role, body("/approve", APPROVAL))).andExpect(status().isForbidden());
        verifyNoInteractions(gateway);
        mvc.perform(as("ADMIN", body("/approve", APPROVAL))).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("ACTIVE")).andExpect(jsonPath("$.rateBasisPoints").value(150)).andExpect(jsonPath("$.address").doesNotExist());
        verify(gateway).approve(SHOP, 3, 150, 0, "M-1");
        verify(trail).record(anyString(), isNull(), eq("ACQUIRING_MERCHANT_APPROVE"), eq("SUCCESS"), contains(SHOP.toString()));
        for (var invalid : List.of(APPROVAL.replace("150", "10001"), APPROVAL.replace("M-1", "M 1"), APPROVAL.replace("3,", "0,"))) mvc.perform(as("ADMIN", body("/approve", invalid))).andExpect(status().isBadRequest());
        mvc.perform(as("ADMIN", body("/reject", "{\"expectedRevision\":3,\"reasonCode\":\"просто\"}"))).andExpect(status().isBadRequest());
        mvc.perform(as("ADMIN", body("/state", "{\"expectedRevision\":3,\"state\":\"SUBMITTED\",\"reasonCode\":\"RISK\"}"))).andExpect(status().isBadRequest());
    }
    @Test void privilegedReadersSeeApplications() throws Exception {
        when(gateway.merchants(MerchantState.MERCHANT_STATE_SUBMITTED, 50, null)).thenReturn(ListMerchantsResponse.newBuilder().addMerchants(shop(MerchantState.MERCHANT_STATE_SUBMITTED)).build());
        for (var role : List.of("SUPER_ADMIN", "ADMIN", "REGULATOR", "SECURITY")) mvc.perform(as(role, get(API))).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.merchants[0].name").value("Крамниця")).andExpect(jsonPath("$.nextPageToken").doesNotExist());
        mvc.perform(as("MANAGER", get(API))).andExpect(status().isForbidden());
    }
    private static MerchantReview.Builder shop(MerchantState state) {
        return MerchantReview.newBuilder().setMerchantId(SHOP.toString()).setClientId(SHOP.toString()).setState(state).setRevision(3).setChannel(Channel.CHANNEL_ONLINE).setName("Крамниця").setMcc("5732").setUpdatedAt(Timestamp.newBuilder().setSeconds(1));
    }
    private static MockHttpServletRequestBuilder body(String path, String body) { return post(API + "/" + SHOP + path).contentType(MediaType.APPLICATION_JSON).content(body); }
    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) { return request.with(authentication(PaymentBackofficeControllerTest.actor(role))).with(csrf()); }
}
