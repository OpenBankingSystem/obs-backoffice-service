package ua.obs.backoffice.infrastructure.grpc.client;

import io.grpc.*;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import ua.obs.backoffice.auth.api.v1.*;
import ua.obs.backoffice.application.port.AuthDirectoryAccess;
import ua.obs.backoffice.domain.model.EmployeeIdentity;
import ua.obs.backoffice.infrastructure.config.AuthDependencyProperties;
import ua.obs.backoffice.infrastructure.exception.AccessDependencyException;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;

@Component
public final class GrpcAuthAccess implements AuthDirectoryAccess {
    private static final Set<String> ROLES = Set.of("ADMIN", "MANAGER", "SUPER_ADMIN", "REGULATOR", "SECURITY");
    private static final int MAX_INBOUND_MESSAGE_SIZE = 16384;
    private final ManagedChannel channel;
    private final AuthDependencyProperties properties;
    private final Clock clock;
    /** The channel comes from Spring gRPC, which applies global interceptors and owns its shutdown. */
    public GrpcAuthAccess(AuthDependencyProperties properties, GrpcChannelFactory channels, Clock clock) {
        this.properties = properties; this.clock = clock;
        channel = properties.endpoint() == null || properties.endpoint().isBlank() ? null
                : channels.createChannel(properties.endpoint(), GrpcChannelPolicy.options(MAX_INBOUND_MESSAGE_SIZE));
    }
    public BackofficePrincipal authenticate(String token, String ip) {
        try {
            var reply = stub().resolveAccessContext(ResolveAccessContextRequest.newBuilder().setAccessToken(token)
                    .setExpectedAudience(properties.audience()).setClientIp(ip).build());
            if (!reply.getValid()) throw new AccessDependencyException(401, "INVALID_ACCESS_TOKEN");
            if (!reply.hasExpiresAt() || !reply.hasMfaVerifiedAt() || reply.getSessionId().isBlank()
                    || !instant(reply.getExpiresAt()).isAfter(clock.instant()) || instant(reply.getMfaVerifiedAt()).isAfter(clock.instant().plusSeconds(30)))
                throw new IllegalArgumentException("Invalid Auth context");
            return new BackofficePrincipal(identifier(reply.getEmployeeId()), reply.getEmail(), reply.getDisplayName(),
                    roles(reply.getRolesList()), instant(reply.getMfaVerifiedAt()), ip, identifier(reply.getSessionId()));
        } catch (StatusRuntimeException rejected) {
            throw GrpcFailures.auth(AuthAccessServiceGrpc.getResolveAccessContextMethod().getFullMethodName(), rejected);
        }
        catch (IllegalArgumentException rejected) { throw new AccessDependencyException(503, "INVALID_AUTH_CONTEXT"); }
    }
    @Override public EmployeeIdentity requireEmployee(UUID id) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof BackofficePrincipal actor)
                || !(authentication.getCredentials() instanceof String token))
            throw new AccessDependencyException(401, "AUTHENTICATION_REQUIRED");
        try {
            var reply = stub().readEmployee(ReadEmployeeRequest.newBuilder().setEmployeeId(id.toString()).setAccessToken(token)
                    .setExpectedAudience(properties.audience()).setClientIp(actor.clientIp()).build());
            if (!reply.getFound()) throw new AccessDependencyException(404, "EMPLOYEE_NOT_FOUND");
            if (!id.equals(identifier(reply.getEmployeeId()))) throw new IllegalArgumentException("Employee mismatch");
            return new EmployeeIdentity(id, reply.getEmail(), reply.getDisplayName(), roles(reply.getRolesList()), reply.getActive());
        } catch (StatusRuntimeException rejected) {
            throw GrpcFailures.auth(AuthAccessServiceGrpc.getReadEmployeeMethod().getFullMethodName(), rejected);
        }
        catch (IllegalArgumentException rejected) { throw new AccessDependencyException(503, "INVALID_AUTH_CONTEXT"); }
    }
    private AuthAccessServiceGrpc.AuthAccessServiceBlockingStub stub() {
        if (channel == null) throw new AccessDependencyException(503, "AUTH_UNAVAILABLE");
        return AuthAccessServiceGrpc.newBlockingStub(channel).withDeadlineAfter(properties.timeout().toMillis(), TimeUnit.MILLISECONDS);
    }
    private static Set<String> roles(List<String> values) {
        if (values.isEmpty() || !ROLES.containsAll(values)) throw new IllegalArgumentException("Unknown employee roles");
        return Set.copyOf(values);
    }
    private static UUID identifier(String value) {
        UUID id = UUID.fromString(value);
        if (!id.toString().equals(value) || id.variant() != 2) throw new IllegalArgumentException("Invalid identifier");
        return id;
    }
    private static Instant instant(com.google.protobuf.Timestamp value) { return Instant.ofEpochSecond(value.getSeconds(), value.getNanos()); }
}
