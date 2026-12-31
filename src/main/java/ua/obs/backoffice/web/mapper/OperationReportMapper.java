package ua.obs.backoffice.web.mapper;

import java.time.Instant;
import ua.obs.backoffice.web.request.OperationReportSelection;
import ua.obs.backoffice.web.response.OperationReportResponse;
import ua.obs.report.api.v1.OperationKind;
import ua.obs.report.api.v1.OperationReport;
import ua.obs.report.api.v1.OperationReportRequest;

public final class OperationReportMapper {
    private OperationReportMapper() {}

    public static OperationReportRequest request(OperationReportSelection selection) {
        var request = OperationReportRequest.newBuilder()
                .setKind(OperationKind.valueOf("OPERATION_KIND_" + selection.kind().name())).setFrom(selection.from().toString()).setTo(selection.to().toString());
        if (selection.clientId() != null) request.setClientId(selection.clientId().toString());
        return request.build();
    }

    public static OperationReportResponse response(OperationReport report) {
        return new OperationReportResponse(report.getKind().name().substring("OPERATION_KIND_".length()),
                report.hasClientId() ? report.getClientId() : null, report.getFrom(), report.getTo(),
                report.getCreated(), report.getExecuted(), report.getRejected(), report.getCancelled(), report.getProcessing(),
                report.getNotSubmitted(), Instant.ofEpochSecond(report.getObservedTo().getSeconds(), report.getObservedTo().getNanos()),
                report.getStagesList().stream().map(stage -> new OperationReportResponse.Stage(stage.getStage(), stage.getOperations(),
                        stage.hasMedianMillis() ? stage.getMedianMillis() : null, stage.hasP95Millis() ? stage.getP95Millis() : null)).toList(),
                report.getFailuresList().stream().map(failure -> new OperationReportResponse.Failure(failure.getAction(),
                        failure.getOutcome(), failure.getReasonCode(), failure.getEvents(), failure.getOperations())).toList());
    }
}
