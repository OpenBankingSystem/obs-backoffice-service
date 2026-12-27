package ua.obs.backoffice.web;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.google.protobuf.ByteString;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.backoffice.infrastructure.grpc.gateway.TicketGateway;
import ua.obs.ticket.api.v1.*;

@WebMvcTest(TicketController.class)
@Import({PaymentBackofficeControllerTest.MethodSecurity.class, BusinessAudit.class})
class TicketControllerTest {
    private static final String API = "/api/backoffice/v1/tickets";
    private static final UUID TICKET = UUID.fromString("019d0100-0000-7000-8000-000000000001");
    private static final UUID MESSAGE = UUID.fromString("019d0100-0000-7000-8000-000000000002");
    private static final String REPLY = "{\"content\":\"Секретна відповідь\",\"internalNote\":false}";
    @Autowired MockMvc mvc;
    @MockitoBean TicketGateway gateway;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;

    @Test void readersSeeTheQueueAndTheConversation() throws Exception {
        when(gateway.list(TicketQueue.TICKET_QUEUE_UNASSIGNED, null, "картка", null, 0, 50)).thenReturn(ListTicketsResponse.newBuilder().addTickets(ticket()).setTotal(7).build());
        when(gateway.thread(TICKET, 0, 100)).thenReturn(TicketThread.newBuilder().setTicket(ticket()).setTotalMessages(1).addMessages(message()).build());
        for (var role : List.of("SUPER_ADMIN", "ADMIN", "SECURITY", "REGULATOR")) {
            mvc.perform(as(role, get(API).param("queue", "UNASSIGNED").param("query", "картка"))).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.total").value(7)).andExpect(jsonPath("$.tickets[0].state").value("NEW")).andExpect(jsonPath("$.tickets[0].assignedEmployeeId").doesNotExist());
            mvc.perform(as(role, get(API + "/" + TICKET))).andExpect(status().isOk()).andExpect(jsonPath("$.messages[0].attachments[0].fileName").value("довідка.pdf"));
        }
        mvc.perform(as("MANAGER", get(API))).andExpect(status().isForbidden());
        mvc.perform(as("ADMIN", get(API).param("size", "101"))).andExpect(status().isBadRequest());
        mvc.perform(as("ADMIN", get(API).param("state", "LOST"))).andExpect(status().isBadRequest());
    }
    @Test void managersAnswerWithAGrantAndTheTextStaysOutOfTheAudit() throws Exception {
        when(gateway.write(eq(TICKET), anyString(), anyBoolean(), org.mockito.ArgumentMatchers.startsWith("backoffice:"))).thenReturn(message());
        when(gateway.finish(any(), anyBoolean(), anyString())).thenReturn(ticket());
        for (var role : List.of("SECURITY", "REGULATOR", "MANAGER")) mvc.perform(as(role, json("/messages", REPLY))).andExpect(status().isForbidden());
        verifyNoInteractions(gateway);
        when(grants.existsByEmployeeIdAndPermissionCode(any(), eq("tickets.manage"))).thenReturn(true);
        mvc.perform(as("MANAGER", json("/messages", REPLY))).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(MESSAGE.toString()));
        mvc.perform(as("ADMIN", json("/finish", "{\"outcome\":\"REJECTED\",\"comment\":\"Не наш продукт\"}"))).andExpect(status().isOk());
        verify(gateway).finish(TICKET, true, "Не наш продукт");
        verify(trail).record(anyString(), isNull(), eq("TICKET_REPLY"), eq("SUCCESS"), contains(TICKET.toString()));
        verify(trail, never()).record(any(), any(), any(), any(), contains("Секретна"));
        mvc.perform(as("ADMIN", json("/messages", REPLY.replace("Секретна відповідь", " ")))).andExpect(status().isBadRequest());
        mvc.perform(as("ADMIN", post(API + "/" + TICKET + "/messages").contentType(MediaType.APPLICATION_JSON).content(REPLY))).andExpect(status().isBadRequest());
    }
    @Test void onlyAdministratorsTakeATicketFromAColleague() throws Exception {
        when(gateway.claim(any(), anyBoolean())).thenReturn(ticket());
        when(grants.existsByEmployeeIdAndPermissionCode(any(), anyString())).thenReturn(true);
        mvc.perform(as("MANAGER", json("/claim", "{\"takeOver\":true}"))).andExpect(status().isForbidden());
        verifyNoInteractions(gateway);
        mvc.perform(as("MANAGER", json("/claim", "{\"takeOver\":false}"))).andExpect(status().isOk());
        mvc.perform(as("ADMIN", json("/claim", "{\"takeOver\":true}"))).andExpect(status().isOk());
        verify(gateway).claim(TICKET, true);
    }
    @Test void filesGoBothWaysWithoutABrowserExecutableType() throws Exception {
        when(gateway.upload(eq(TICKET), eq(MESSAGE), eq("договір.html"), any(), anyString())).thenReturn(message().getAttachments(0));
        when(gateway.download(TICKET, MESSAGE)).thenReturn(AttachmentFile.newBuilder().setFileName("договір.html").setContent(ByteString.copyFrom(new byte[] {1, 2})).build());
        String path = API + "/" + TICKET + "/messages/" + MESSAGE + "/attachments";
        mvc.perform(as("ADMIN", multipart(path).file(new MockMultipartFile("file", "договір.html", "text/html", new byte[] {1})).header("Idempotency-Key", "f-1"))).andExpect(status().isOk());
        mvc.perform(as("ADMIN", multipart(path).file(new MockMultipartFile("file", "a", null, new byte[0])).header("Idempotency-Key", "f-2"))).andExpect(status().isBadRequest());
        mvc.perform(as("ADMIN", multipart(path).file(new MockMultipartFile("file", "a", null, new byte[10 * 1024 * 1024 + 1])).header("Idempotency-Key", "f-3"))).andExpect(status().isPayloadTooLarge());
        mvc.perform(as("ADMIN", multipart(path).header("Idempotency-Key", "f-4"))).andExpect(status().isBadRequest());
        mvc.perform(as("REGULATOR", get(API + "/" + TICKET + "/attachments/" + MESSAGE))).andExpect(status().isOk()).andExpect(content().bytes(new byte[] {1, 2}))
                .andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM)).andExpect(header().string("X-Content-Type-Options", "nosniff")).andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment;")));
    }

    private static Ticket ticket() { return Ticket.newBuilder().setTicketId(TICKET.toString()).setUserId(TICKET.toString()).setState(TicketState.TICKET_STATE_NEW).setTitle("Картка").build(); }
    private static TicketMessage message() {
        return TicketMessage.newBuilder().setMessageId(MESSAGE.toString()).setContent("Текст").addAttachments(TicketAttachment.newBuilder().setAttachmentId(MESSAGE.toString()).setFileName("довідка.pdf").setSizeBytes(3)).build();
    }
    private static AbstractMockHttpServletRequestBuilder<?> json(String path, String body) {
        return post(API + "/" + TICKET + path).contentType(MediaType.APPLICATION_JSON).content(body).header("Idempotency-Key", "k-1");
    }
    private static AbstractMockHttpServletRequestBuilder<?> as(String role, AbstractMockHttpServletRequestBuilder<?> request) {
        request.with(authentication(PaymentBackofficeControllerTest.actor(role)));
        request.with(csrf());
        return request;
    }
}
