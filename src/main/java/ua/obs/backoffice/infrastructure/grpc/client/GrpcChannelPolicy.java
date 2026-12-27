package ua.obs.backoffice.infrastructure.grpc.client;

import io.grpc.netty.NettyChannelBuilder;
import java.util.List;
import java.util.Map;
import org.springframework.grpc.client.ChannelBuilderOptions;

/**
 * Per-channel behaviour that Spring gRPC properties cannot express. Keepalive and idle timeout come from
 * {@code spring.grpc.client.default-channel}; this service config replaces its load-balancing entry.
 */
final class GrpcChannelPolicy {
    // round_robin spreads calls over every address the resolver returns (use dns:/// with a headless
    // Service); pick_first would pin all traffic to one pod. Every mutating RPC carries an employee-scoped
    // idempotency key, so replaying UNAVAILABLE is safe. The per-call deadline bounds all attempts together.
    private static final Map<String, ?> SERVICE_CONFIG = Map.of(
            "loadBalancingConfig", List.of(Map.of("round_robin", Map.of())),
            "methodConfig", List.of(Map.of(
                    "name", List.of(Map.of()),
                    "retryPolicy", Map.of(
                            "maxAttempts", 3.0,
                            "initialBackoff", "0.05s",
                            "maxBackoff", "0.3s",
                            "backoffMultiplier", 2.0,
                            "retryableStatusCodes", List.of("UNAVAILABLE")))),
            "retryThrottling", Map.of("maxTokens", 10.0, "tokenRatio", 0.1));

    private GrpcChannelPolicy() { }

    static ChannelBuilderOptions options(int maxInboundMessageSize) {
        return ChannelBuilderOptions.defaults().<NettyChannelBuilder>withCustomizer((target, builder) -> builder
                .defaultServiceConfig(SERVICE_CONFIG).enableRetry().maxInboundMessageSize(maxInboundMessageSize));
    }
}
