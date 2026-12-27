package ua.obs.backoffice.infrastructure.grpc.client;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.exception.AccessDependencyException;

/**
 * The only translation of upstream gRPC statuses. Descriptions may contain internal or customer data, so
 * they are neither forwarded nor logged. A local cause (for example a TLS handshake failure) is logged:
 * it never originates from the peer.
 */
final class GrpcFailures {
    private static final Logger log = LoggerFactory.getLogger(GrpcFailures.class);

    private GrpcFailures() { }

    static BackofficeProblem business(String service, String method, StatusRuntimeException failure) {
        var code = failure.getStatus().getCode();
        log(business(code), service, method, failure.getStatus());
        return switch (code) {
            case INVALID_ARGUMENT, OUT_OF_RANGE -> new BackofficeProblem(400, "UPSTREAM_INVALID_REQUEST");
            case NOT_FOUND -> new BackofficeProblem(404, "RESOURCE_NOT_FOUND");
            case ALREADY_EXISTS -> new BackofficeProblem(409, "RESOURCE_ALREADY_EXISTS");
            case ABORTED, FAILED_PRECONDITION -> new BackofficeProblem(409, "UPSTREAM_CONFLICT");
            case RESOURCE_EXHAUSTED -> "report".equals(service)
                    ? new BackofficeProblem(413, "REPORT_TOO_LARGE")
                    : new BackofficeProblem(429, "UPSTREAM_RATE_LIMITED");
            // The owner may still complete the operation; retry with the same Idempotency-Key.
            case DEADLINE_EXCEEDED -> new BackofficeProblem(504, "UPSTREAM_TIMEOUT");
            // UNAUTHENTICATED/PERMISSION_DENIED reject this workload's mTLS identity: a deployment fault,
            // not an employee login failure.
            default -> new BackofficeProblem(503, "UPSTREAM_UNAVAILABLE");
        };
    }

    static AccessDependencyException auth(String method, StatusRuntimeException failure) {
        var code = failure.getStatus().getCode();
        log(auth(code), "auth", method, failure.getStatus());
        return switch (code) {
            // Auth reports an unusable employee token with valid=false or UNAUTHENTICATED.
            case UNAUTHENTICATED -> new AccessDependencyException(401, "INVALID_ACCESS_TOKEN");
            case DEADLINE_EXCEEDED -> new AccessDependencyException(504, "AUTH_TIMEOUT");
            // PERMISSION_DENIED is Auth rejecting this workload's mTLS identity, never the employee.
            default -> new AccessDependencyException(503, "AUTH_UNAVAILABLE");
        };
    }

    private static Level business(Status.Code code) {
        return switch (code) {
            case INVALID_ARGUMENT, OUT_OF_RANGE, NOT_FOUND, ALREADY_EXISTS, ABORTED, FAILED_PRECONDITION -> Level.DEBUG;
            case UNAUTHENTICATED, PERMISSION_DENIED, UNIMPLEMENTED -> Level.ERROR;
            default -> Level.WARN;
        };
    }

    private static Level auth(Status.Code code) {
        return switch (code) {
            case UNAUTHENTICATED -> Level.DEBUG;
            case PERMISSION_DENIED, UNIMPLEMENTED -> Level.ERROR;
            default -> Level.WARN;
        };
    }

    private static void log(Level level, String service, String method, Status status) {
        log.atLevel(level).setCause(status.getCause())
                .log("gRPC call failed: service={} method={} status={}", service, method, status.getCode());
    }
}
