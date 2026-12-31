package ua.obs.backoffice.infrastructure.grpc.client;

import io.grpc.*;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;

/** Channels come from Spring gRPC, which applies global interceptors (tracing, metrics) and owns their shutdown. */
@Component
public class BusinessGrpcClients {
    private static final Metadata.Key<String> ACTOR = Metadata.Key.of("x-backoffice-employee-id", Metadata.ASCII_STRING_MARSHALLER);
    private static final int MAX_INBOUND_MESSAGE_SIZE = 11 * 1024 * 1024; // A 10 MiB ticket attachment with its fields.
    // Report exports may read multiple pages from the audit warehouse.
    private static final long REPORT_TIMEOUT_MILLIS = 15_000;
    // Onboarding waits up to 15 s for the bank's messaging adapter.
    private static final long DELIVERY_TIMEOUT_MILLIS = 16_000;
    private static final long FILE_TIMEOUT_MILLIS = 10_000;
    private final Map<String, ManagedChannel> transports = new HashMap<>();
    private final BusinessServicesProperties properties;

    public BusinessGrpcClients(BusinessServicesProperties properties, GrpcChannelFactory channels) {
        this.properties = properties;
        for (var peer : properties.endpoints().entrySet()) {
            if (!peer.getValue().isBlank()) transports.put(peer.getKey(),
                    channels.createChannel(peer.getValue(), GrpcChannelPolicy.options(MAX_INBOUND_MESSAGE_SIZE)));
        }
    }

    public <T> T invoke(String service, Function<Channel, T> operation) {
        var actor = BusinessRequestContext.employeeId().toString();
        var transport = transports.get(service);
        if (transport == null) throw new BackofficeProblem(503, "UPSTREAM_UNAVAILABLE");
        var lastMethod = new AtomicReference<String>();
        var channel = ClientInterceptors.intercept(transport, new ClientInterceptor() {
            @Override public <Q, A> ClientCall<Q, A> interceptCall(MethodDescriptor<Q, A> method, CallOptions options, Channel next) {
                lastMethod.set(method.getFullMethodName());
                long timeout = timeout(service, method.getBareMethodName());
                return new ForwardingClientCall.SimpleForwardingClientCall<>(next.newCall(method,
                        options.withDeadlineAfter(timeout, TimeUnit.MILLISECONDS))) {
                    @Override public void start(Listener<A> listener, Metadata headers) {
                        headers.discardAll(ACTOR);
                        headers.put(ACTOR, actor);
                        super.start(listener, headers);
                    }
                };
            }
        });
        try { return operation.apply(channel); }
        catch (StatusRuntimeException failure) { throw GrpcFailures.business(service, lastMethod.get(), failure); }
    }

    private long timeout(String service, String method) {
        if ("report".equals(service)) return REPORT_TIMEOUT_MILLIS;
        if ("DeliverActivation".equals(method)) return DELIVERY_TIMEOUT_MILLIS;
        return "ticket".equals(service) && method.endsWith("Attachment") ? FILE_TIMEOUT_MILLIS : properties.timeout().toMillis();
    }
}
