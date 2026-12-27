package ua.obs.backoffice.infrastructure.grpc.gateway;

import com.google.protobuf.Timestamp;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Component;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.payment.api.v1.*;

@Component
public class PaymentBackofficeGateway {
    private final BusinessGrpcClients clients;

    public PaymentBackofficeGateway(BusinessGrpcClients clients) {
        this.clients = clients;
    }

    public PaymentPage list(UUID clientId, String state, String type, String currency, Instant from, Instant to, int page, int size) {
        page(page, size);
        if (currency != null && !currency.matches("[A-Z]{3}|[0-9]{3}")) throw invalid();
        if (from != null && to != null && !from.isBefore(to)) throw invalid();
        var request = BackofficeListPaymentsRequest.newBuilder().setEmployeeId(employee()).setPage(page).setSize(size);
        if (clientId != null) request.setClientId(clientId.toString());
        if (state != null) {
            try {
                var value = PaymentState.valueOf("PAYMENT_STATE_" + state);
                if (value == PaymentState.PAYMENT_STATE_UNSPECIFIED) throw invalid();
                request.setState(value);
            } catch (IllegalArgumentException failure) {
                throw invalid();
            }
        }
        if (type != null) {
            try {
                var value = PaymentType.valueOf("PAYMENT_TYPE_" + type);
                if (value == PaymentType.PAYMENT_TYPE_UNSPECIFIED) throw invalid();
                request.setType(value);
            } catch (IllegalArgumentException failure) {
                throw invalid();
            }
        }
        if (currency != null) request.setCurrency(currency);
        if (from != null) request.setCreatedFrom(timestamp(from));
        if (to != null) request.setCreatedTo(timestamp(to));
        return clients.invoke("payment", channel -> PaymentBackofficeServiceGrpc.newBlockingStub(channel)
                .listPayments(request.build()));
    }

    public Payment read(UUID paymentId, UUID clientId) {
        if (paymentId == null) throw invalid();
        var request = BackofficeReadPaymentRequest.newBuilder().setEmployeeId(employee()).setPaymentId(paymentId.toString());
        if (clientId != null) request.setClientId(clientId.toString());
        return clients.invoke("payment", channel -> PaymentBackofficeServiceGrpc.newBlockingStub(channel)
                .readPayment(request.build()));
    }

    public BackofficePaymentHistoryPage history(UUID paymentId, UUID clientId, int page, int size) {
        page(page, size);
        if (paymentId == null) throw invalid();
        var request = BackofficeListHistoryRequest.newBuilder().setEmployeeId(employee()).setPaymentId(paymentId.toString())
                .setPage(page).setSize(size);
        if (clientId != null) request.setClientId(clientId.toString());
        return clients.invoke("payment", channel -> PaymentBackofficeServiceGrpc.newBlockingStub(channel)
                .listHistory(request.build()));
    }

    private static String employee() {
        return BusinessRequestContext.employeeId().toString();
    }

    private static Timestamp timestamp(Instant value) {
        if (value.getEpochSecond() < -62135596800L || value.getEpochSecond() > 253402300799L) throw invalid();
        return Timestamp.newBuilder().setSeconds(value.getEpochSecond()).setNanos(value.getNano()).build();
    }

    private static void page(int page, int size) {
        if (page < 0 || page > 10000 || size < 1 || size > 100) throw invalid();
    }

    private static BackofficeProblem invalid() {
        return new BackofficeProblem(400, "INVALID_PAYMENT_FILTER");
    }
}
