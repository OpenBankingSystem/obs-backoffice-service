package ua.obs.backoffice.infrastructure.grpc.client;

import static org.assertj.core.api.Assertions.assertThat;

import io.grpc.Status;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GrpcFailuresTest {
    private static final String METHOD = "obs.test.v1.TestService/Call";

    @Test void businessStatusesMapToStableHttpSemanticsWithoutUpstreamDescriptions() {
        var expected = Map.ofEntries(
                Map.entry(Status.Code.INVALID_ARGUMENT, "400 UPSTREAM_INVALID_REQUEST"),
                Map.entry(Status.Code.OUT_OF_RANGE, "400 UPSTREAM_INVALID_REQUEST"),
                Map.entry(Status.Code.NOT_FOUND, "404 RESOURCE_NOT_FOUND"),
                Map.entry(Status.Code.ALREADY_EXISTS, "409 RESOURCE_ALREADY_EXISTS"),
                Map.entry(Status.Code.ABORTED, "409 UPSTREAM_CONFLICT"),
                Map.entry(Status.Code.FAILED_PRECONDITION, "409 UPSTREAM_CONFLICT"),
                Map.entry(Status.Code.RESOURCE_EXHAUSTED, "429 UPSTREAM_RATE_LIMITED"),
                Map.entry(Status.Code.DEADLINE_EXCEEDED, "504 UPSTREAM_TIMEOUT"),
                Map.entry(Status.Code.UNAVAILABLE, "503 UPSTREAM_UNAVAILABLE"),
                Map.entry(Status.Code.UNAUTHENTICATED, "503 UPSTREAM_UNAVAILABLE"),
                Map.entry(Status.Code.PERMISSION_DENIED, "503 UPSTREAM_UNAVAILABLE"),
                Map.entry(Status.Code.INTERNAL, "503 UPSTREAM_UNAVAILABLE"));
        expected.forEach((code, mapped) -> {
            var problem = GrpcFailures.business("account", METHOD,
                    Status.fromCode(code).withDescription("customer 4111 and private host").asRuntimeException());
            assertThat(problem.httpStatus() + " " + problem.code()).as(code.name()).isEqualTo(mapped);
            assertThat(problem.getMessage()).doesNotContain("customer");
        });
    }

    @Test void authRejectingThisWorkloadIsADependencyFailureNotAnEmployeeDenial() {
        var expected = Map.of(
                Status.Code.UNAUTHENTICATED, "401 INVALID_ACCESS_TOKEN",
                Status.Code.PERMISSION_DENIED, "503 AUTH_UNAVAILABLE",
                Status.Code.DEADLINE_EXCEEDED, "504 AUTH_TIMEOUT",
                Status.Code.UNAVAILABLE, "503 AUTH_UNAVAILABLE");
        expected.forEach((code, mapped) -> {
            var failure = GrpcFailures.auth(METHOD, Status.fromCode(code).withDescription("token detail").asRuntimeException());
            assertThat(failure.status() + " " + failure.code()).as(code.name()).isEqualTo(mapped);
        });
    }
}
