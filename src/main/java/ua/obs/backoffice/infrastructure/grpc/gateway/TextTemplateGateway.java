package ua.obs.backoffice.infrastructure.grpc.gateway;

import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.template.api.v1.*;

@Component
public class TextTemplateGateway {
    private final BusinessGrpcClients clients;
    public TextTemplateGateway(BusinessGrpcClients clients) { this.clients = clients; }

    public List<Template> list(Category category) {
        var request = ListTemplatesRequest.newBuilder().setEmployeeId(employee()).setCategory(category).build();
        return clients.invoke("template", channel -> TemplateAdminServiceGrpc.newBlockingStub(channel).listTemplates(request)).getTemplatesList();
    }
    public Template get(String code, String language) {
        var request = GetTemplateRequest.newBuilder().setEmployeeId(employee()).setCode(code).setLanguage(language).build();
        return clients.invoke("template", channel -> TemplateAdminServiceGrpc.newBlockingStub(channel).getTemplate(request));
    }
    public Template save(String code, String language, long expectedRevision, TemplateContent content) {
        var request = SaveTemplateRequest.newBuilder().setEmployeeId(employee()).setCode(code).setLanguage(language).setExpectedRevision(expectedRevision).setContent(content).build();
        return clients.invoke("template", channel -> TemplateAdminServiceGrpc.newBlockingStub(channel).saveTemplate(request));
    }
    public RenderedTemplate preview(String code, String language, Map<String, String> values) {
        var request = PreviewTemplateRequest.newBuilder().setEmployeeId(employee()).setCode(code).setLanguage(language).putAllValues(values).build();
        return clients.invoke("template", channel -> TemplateAdminServiceGrpc.newBlockingStub(channel).previewTemplate(request));
    }
    public Template publish(String code, String language, long expectedRevision) {
        var request = PublishTemplateRequest.newBuilder().setEmployeeId(employee()).setCode(code).setLanguage(language).setExpectedRevision(expectedRevision).build();
        return clients.invoke("template", channel -> TemplateAdminServiceGrpc.newBlockingStub(channel).publishTemplate(request));
    }
    private static String employee() { return BusinessRequestContext.employeeId().toString(); }
}
