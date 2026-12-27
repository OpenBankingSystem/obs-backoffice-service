package ua.obs.backoffice.infrastructure.grpc.gateway;

import java.util.List;
import org.springframework.stereotype.Component;
import ua.obs.audit.api.v1.*;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;

@Component
public class AuditQueryGateway {
    private final BusinessGrpcClients clients;
    public AuditQueryGateway(BusinessGrpcClients clients) { this.clients = clients; }

    public AuditEventPage search(AuditFilter filter, Integer size, String pageToken) {
        AuditQueryValidation.filter(filter);
        var request = SearchAuditEventsRequest.newBuilder().setEmployeeId(BusinessRequestContext.employeeId().toString())
                .setFilter(filter).setSize(AuditQueryValidation.size(size));
        String token = AuditQueryValidation.pageToken(pageToken);
        if (token != null) request.setPageToken(token);
        return clients.invoke("audit", channel -> AuditBackofficeServiceGrpc.newBlockingStub(channel).searchEvents(request.build()));
    }

    public AuditAggregation aggregate(AuditFilter filter, List<AuditGroupBy> groupBy, Integer limit) {
        AuditQueryValidation.filter(filter);
        int maximum = AuditQueryValidation.aggregation(groupBy, limit);
        var request = AggregateAuditEventsRequest.newBuilder().setEmployeeId(BusinessRequestContext.employeeId().toString())
                .setFilter(filter).addAllGroupBy(groupBy).setLimit(maximum).build();
        return clients.invoke("audit", channel -> AuditBackofficeServiceGrpc.newBlockingStub(channel).aggregateEvents(request));
    }
}
