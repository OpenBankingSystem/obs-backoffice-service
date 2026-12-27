package ua.obs.backoffice.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import ua.obs.backoffice.infrastructure.grpc.gateway.TextTemplateGateway;
import ua.obs.template.api.v1.*;

@WebMvcTest(TextTemplateController.class)
@Import({PaymentBackofficeControllerTest.MethodSecurity.class, BusinessAudit.class})
class TextTemplateControllerTest {
    private static final String API = "/api/backoffice/v1/text-templates/PAYMENT_EXECUTED/uk";
    private static final String BODY = """
            {"expectedRevision":0,"content":{"category":"MESSAGE","format":"TEXT","title":"Виконано","subject":"Платіж {{number}}","body":"Готово",
             "variables":[{"name":"number","label":"Номер","type":"TEXT","required":true}]}}""";
    private static final Template SAVED = Template.newBuilder().setCode("PAYMENT_EXECUTED").setLanguage("uk").setRevision(1).setAuthor("a").setContent(TemplateContent.newBuilder()
            .setCategory(Category.CATEGORY_MESSAGE).setFormat(Format.FORMAT_TEXT).setTitle("Виконано").setSubject("Платіж {{number}}").setBody("Готово")
            .addVariables(Variable.newBuilder().setName("number").setLabel("Номер").setType(VariableType.VARIABLE_TYPE_TEXT).setRequired(true))).build();
    @Autowired MockMvc mvc;
    @MockitoBean TextTemplateGateway gateway;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;

    @Test void administratorsWriteAndPublishOthersOnlyRead() throws Exception {
        when(gateway.save(any(), any(), anyLong(), any())).thenReturn(SAVED);
        when(gateway.publish(any(), any(), anyLong())).thenReturn(SAVED);
        when(gateway.get(any(), any())).thenReturn(SAVED);
        for (var role : List.of("SECURITY", "REGULATOR", "MANAGER")) {
            mvc.perform(as(role, put(API), BODY)).andExpect(status().isForbidden());
            mvc.perform(as(role, post(API + "/publish"), "{\"expectedRevision\":1}")).andExpect(status().isForbidden());
        }
        verifyNoInteractions(gateway);
        mvc.perform(as("ADMIN", put(API), BODY)).andExpect(status().isOk()).andExpect(jsonPath("$.content.variables[0].type").value("TEXT"));
        var content = ArgumentCaptor.forClass(TemplateContent.class);
        verify(gateway).save(eq("PAYMENT_EXECUTED"), eq("uk"), eq(0L), content.capture());
        assertThat(content.getValue()).isEqualTo(SAVED.getContent());
        mvc.perform(as("SUPER_ADMIN", post(API + "/publish"), "{\"expectedRevision\":1}")).andExpect(status().isOk());
        verify(trail).record(anyString(), isNull(), eq("TEXT_TEMPLATE_PUBLISH"), eq("SUCCESS"), contains("PAYMENT_EXECUTED:uk"));
        mvc.perform(as("REGULATOR", get(API), "")).andExpect(status().isOk()).andExpect(jsonPath("$.content.body").value("Готово"));
        for (var invalid : List.of(BODY.replace("MESSAGE", "LETTER"), BODY.replace("\"Готово\"", "\"\""), BODY.replace(":0,", ":-1,")))
            mvc.perform(as("ADMIN", put(API), invalid)).andExpect(status().isBadRequest());
    }
    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request, String body) {
        return request.with(authentication(PaymentBackofficeControllerTest.actor(role))).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
