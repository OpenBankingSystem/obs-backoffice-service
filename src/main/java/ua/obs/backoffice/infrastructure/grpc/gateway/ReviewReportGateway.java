package ua.obs.backoffice.infrastructure.grpc.gateway;

import org.springframework.stereotype.Component;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.report.api.v1.ReviewReport;
import ua.obs.report.api.v1.ReviewReportRequest;
import ua.obs.report.api.v1.ReviewReportServiceGrpc;

@Component
public class ReviewReportGateway {
    private final BusinessGrpcClients clients;
    public ReviewReportGateway(BusinessGrpcClients clients) { this.clients = clients; }

    public ReviewReport read(ReviewReportRequest selection) {
        var request = authenticated(selection);
        return clients.invoke("report", channel -> ReviewReportServiceGrpc.newBlockingStub(channel).getReviewReport(request));
    }

    public byte[] export(ReviewReportRequest selection) {
        var request = authenticated(selection);
        return clients.invoke("report", channel -> ReviewReportServiceGrpc.newBlockingStub(channel)
                .exportReviewCsv(request).getContent().toByteArray());
    }

    private static ReviewReportRequest authenticated(ReviewReportRequest selection) {
        return selection.toBuilder().setEmployeeId(BusinessRequestContext.employeeId().toString()).build();
    }
}
