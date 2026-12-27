package ua.obs.backoffice.web;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.grpc.gateway.PaymentBackofficeGateway;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.infrastructure.security.BusinessAuthorization;
import ua.obs.payment.api.v1.BackofficePaymentHistoryPage;
import ua.obs.payment.api.v1.Payment;
import ua.obs.payment.api.v1.PaymentPage;

@WebMvcTest(PaymentBackofficeController.class)
@Import(PaymentBackofficeControllerTest.MethodSecurity.class)
class PaymentBackofficeControllerTest {
    @org.springframework.test.context.bean.override.mockito.MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;
    static final UUID EMPLOYEE = UUID.fromString("099b51f7-ce7d-4628-9dba-e53a1e9e6607");
    static final UUID PAYMENT = UUID.fromString("01991df1-1000-7000-8000-000000000007");
    @Autowired MockMvc mvc;
    @MockitoBean PaymentBackofficeGateway gateway;
    @MockitoBean BusinessAudit audit;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @BeforeEach void setup() {
        when(audit.execute(anyString(), anyString(), any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(2)).get());
        when(gateway.list(any(), any(), any(), any(), any(), any(), anyInt(), anyInt())).thenReturn(PaymentPage.newBuilder().setSize(50).build());
        when(gateway.read(any(), any())).thenReturn(Payment.getDefaultInstance());
        when(gateway.history(any(), any(), anyInt(), anyInt())).thenReturn(BackofficePaymentHistoryPage.getDefaultInstance());
    }
    @Test void fourPrivilegedRolesCanBrowseReadAndSeeHistory() throws Exception {
        for (String role : List.of("ADMIN", "SUPER_ADMIN", "SECURITY", "REGULATOR")) {
            var actor = authentication(actor(role));
            mvc.perform(get("/api/backoffice/v1/payments").with(actor)).andExpect(status().isOk());
            mvc.perform(get("/api/backoffice/v1/payments/{id}", PAYMENT).with(actor)).andExpect(status().isOk());
            mvc.perform(get("/api/backoffice/v1/payments/{id}/history", PAYMENT).with(actor)).andExpect(status().isOk());
        }
        verify(audit, times(4)).execute(eq("PAYMENTS_LIST"), eq("payments"), any());
        verify(audit, times(4)).execute(eq("PAYMENT_READ"), eq("payment:" + PAYMENT), any());
        verify(audit, times(4)).execute(eq("PAYMENT_HISTORY"), eq("payment:" + PAYMENT), any());
    }
    @Test void managerRequiresSpecificLiveGrantAndDeniedCallsNeverReachPaymentOwner() throws Exception {
        mvc.perform(get("/api/backoffice/v1/payments").with(authentication(actor("MANAGER"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(gateway);
        when(grants.existsByEmployeeIdAndPermissionCode(EMPLOYEE, "payments.read")).thenReturn(true);
        mvc.perform(get("/api/backoffice/v1/payments").with(authentication(actor("MANAGER"))))
                .andExpect(status().isOk());
        when(grants.existsByEmployeeIdAndPermissionCode(EMPLOYEE, "payments.read")).thenReturn(false);
        mvc.perform(get("/api/backoffice/v1/payments/{id}/history", PAYMENT).with(authentication(actor("MANAGER"))))
                .andExpect(status().isForbidden());
        verify(gateway, times(1)).list(null, null, null, null, null, null, 0, 50);
        verify(gateway, never()).history(any(), any(), anyInt(), anyInt());
    }
    @Test void rejectsInvalidPagingEnumsAndDoesNotExposePaymentMutations() throws Exception {
        var actor = authentication(actor("ADMIN"));
        for (String query : List.of("size=101", "page=10001", "state=UNKNOWN", "type=UNKNOWN", "currency=uah"))
            mvc.perform(get("/api/backoffice/v1/payments?" + query).with(actor)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/backoffice/v1/payments/{id}/submit", PAYMENT).with(actor).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/backoffice/v1/payments").with(actor).with(csrf()))
                .andExpect(status().isMethodNotAllowed());
        verifyNoInteractions(gateway);
    }
    static UsernamePasswordAuthenticationToken actor(String role) {
        var principal = new BackofficePrincipal(EMPLOYEE, "reader@example.test", "Reader", Set.of(role), Instant.now(), "127.0.0.1");
        return UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }
    @TestConfiguration(proxyBeanMethods = false) @EnableMethodSecurity
    @Import(BusinessAuthorization.class)
    @org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
    static class MethodSecurity {
        @org.springframework.context.annotation.Bean
        org.springframework.security.web.SecurityFilterChain securityFilterChain(
                org.springframework.security.config.annotation.web.builders.HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(requests -> requests.anyRequest().authenticated()).build();
        }
    }
}
