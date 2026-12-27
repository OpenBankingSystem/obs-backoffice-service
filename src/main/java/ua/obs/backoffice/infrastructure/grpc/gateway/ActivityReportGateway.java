package ua.obs.backoffice.infrastructure.grpc.gateway;

import org.springframework.stereotype.Component;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.report.api.v1.ActivityReport;
import ua.obs.report.api.v1.ActivityReportRequest;
import ua.obs.report.api.v1.ActivityReportServiceGrpc;

@Component
public class ActivityReportGateway {
    private final BusinessGrpcClients clients;
    public ActivityReportGateway(BusinessGrpcClients clients) { this.clients = clients; }

    public ActivityReport read(ActivityReportRequest selection) {
        var request = authenticated(selection);
        return clients.invoke("report", channel -> ActivityReportServiceGrpc.newBlockingStub(channel).getActivityReport(request));
    }

    public byte[] export(ActivityReportRequest selection) {
        var request = authenticated(selection);
        if (request.hasPageToken() || request.hasSize()) throw new BackofficeProblem(400, "INVALID_REQUEST");
        return clients.invoke("report", channel -> ActivityReportServiceGrpc.newBlockingStub(channel)
                .exportActivityCsv(request).getContent().toByteArray());
    }

    private static ActivityReportRequest authenticated(ActivityReportRequest selection) {
        if (!selection.hasClientId() && !selection.hasUserId()) throw new BackofficeProblem(400, "INVALID_REQUEST");
        return selection.toBuilder().setEmployeeId(BusinessRequestContext.employeeId().toString()).build();
    }
}
