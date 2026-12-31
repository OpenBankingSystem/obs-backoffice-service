package ua.obs.backoffice.infrastructure.grpc.gateway;

import org.springframework.stereotype.Component;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.report.api.v1.OperationReport;
import ua.obs.report.api.v1.OperationReportRequest;
import ua.obs.report.api.v1.OperationReportServiceGrpc;

@Component
public class OperationReportGateway {
    private final BusinessGrpcClients clients;
    public OperationReportGateway(BusinessGrpcClients clients) { this.clients = clients; }

    public OperationReport read(OperationReportRequest selection) {
        var request = authenticated(selection);
        return clients.invoke("report", channel -> OperationReportServiceGrpc.newBlockingStub(channel).getOperationReport(request));
    }

    public byte[] export(OperationReportRequest selection) {
        var request = authenticated(selection);
        return clients.invoke("report", channel -> OperationReportServiceGrpc.newBlockingStub(channel)
                .exportOperationCsv(request).getContent().toByteArray());
    }

    private static OperationReportRequest authenticated(OperationReportRequest selection) {
        return selection.toBuilder().setEmployeeId(BusinessRequestContext.employeeId().toString()).build();
    }
}
