package ua.obs.backoffice.infrastructure.grpc.gateway;

import com.google.protobuf.Timestamp;
import java.net.InetAddress;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import ua.obs.audit.api.v1.AuditFilter;
import ua.obs.audit.api.v1.AuditGroupBy;
import ua.obs.backoffice.domain.exception.BackofficeProblem;

/** Mirrors the bounded query contract before an expensive warehouse request. */
final class AuditQueryValidation {
    private static final Instant EARLIEST = Instant.parse("2000-01-01T00:00:00Z");
    private static final Instant LATEST = Instant.parse("2100-01-01T00:00:00Z");
    private AuditQueryValidation() { }

    static void filter(AuditFilter filter) {
        if (filter == null || !filter.hasOccurredFrom() || !filter.hasOccurredTo()) throw invalid();
        Instant from = instant(filter.getOccurredFrom()).truncatedTo(ChronoUnit.MICROS);
        Instant to = instant(filter.getOccurredTo()).truncatedTo(ChronoUnit.MICROS);
        if (!from.isBefore(to) || from.isBefore(EARLIEST) || to.isAfter(LATEST)) throw invalid();
        boolean scoped = filter.hasClientId() || filter.hasActorId() || filter.hasResourceId() || filter.hasSessionId();
        if (Duration.between(from, to).compareTo(Duration.ofDays(scoped ? 366 : 31)) > 0) throw invalid();
        if (filter.hasClientId() && !canonicalUuid(filter.getClientId())) throw invalid();
        if (filter.hasActorType() && (filter.getActorType().name().endsWith("UNSPECIFIED")
                || filter.getActorType().name().equals("UNRECOGNIZED"))) throw invalid();
        if (filter.hasActorId() && !validActor(filter)) throw invalid();
        values(filter.getOperationsList(), value -> !value.name().endsWith("UNSPECIFIED") && !value.name().equals("UNRECOGNIZED"));
        values(filter.getOutcomesList(), value -> !value.name().endsWith("UNSPECIFIED") && !value.name().equals("UNRECOGNIZED"));
        values(filter.getChannelsList(), value -> !value.name().endsWith("UNSPECIFIED") && !value.name().equals("UNRECOGNIZED"));
        values(filter.getActionsList(), value -> value.matches("[A-Z][A-Z0-9_]{2,63}"));
        values(filter.getSourcesList(), value -> value.matches("[a-z][a-z0-9-]{1,63}"));
        if (filter.hasResourceType() && !filter.getResourceType().matches("[A-Z][A-Z0-9_]{1,63}")) throw invalid();
        if (filter.hasResourceId() && !token(filter.getResourceId(), 128)) throw invalid();
        if (filter.hasSessionId() && !filter.getSessionId().matches("[A-Za-z0-9._:-]{1,64}")) throw invalid();
        if (filter.hasIpAddress()) {
            String address = filter.getIpAddress();
            if (address.isEmpty() || address.length() > 45 || address.indexOf('%') >= 0) throw invalid();
            try { InetAddress.ofLiteral(address); } catch (IllegalArgumentException exception) { throw invalid(); }
        }
    }

    static int size(Integer value) {
        if (value == null) return 50;
        if (value < 1 || value > 200) throw invalid();
        return value;
    }

    static String pageToken(String value) {
        if (value == null || value.isEmpty()) return null;
        if (!value.matches("[A-Za-z0-9_-]{1,256}")) throw invalid();
        return value;
    }

    static int aggregation(List<AuditGroupBy> groups, Integer limit) {
        if (groups == null || groups.isEmpty() || groups.size() > 3 || groups.stream().distinct().count() != groups.size()
                || groups.stream().anyMatch(value -> value == null || value == AuditGroupBy.AUDIT_GROUP_BY_UNSPECIFIED
                        || value == AuditGroupBy.UNRECOGNIZED)) throw invalid();
        if (limit == null) return 100;
        if (limit < 1 || limit > 1000) throw invalid();
        return limit;
    }

    private static Instant instant(Timestamp value) {
        if (value.getNanos() < 0 || value.getNanos() > 999_999_999) throw invalid();
        try { return Instant.ofEpochSecond(value.getSeconds(), value.getNanos()); }
        catch (java.time.DateTimeException exception) { throw invalid(); }
    }

    private static boolean validActor(AuditFilter filter) {
        String id = filter.getActorId();
        if (!filter.hasActorType()) return token(id, 200);
        return switch (filter.getActorType()) {
            case AUDIT_ACTOR_TYPE_CUSTOMER_USER, AUDIT_ACTOR_TYPE_EMPLOYEE -> canonicalUuid(id);
            case AUDIT_ACTOR_TYPE_ANONYMOUS -> canonicalUuid(id) && UUID.fromString(id).version() == 7;
            case AUDIT_ACTOR_TYPE_SYSTEM -> id.matches("[a-z][a-z0-9-]{1,63}");
            case AUDIT_ACTOR_TYPE_WORKLOAD -> spiffe(id);
            default -> false;
        };
    }

    private static boolean spiffe(String value) {
        if (value.length() > 200) return false;
        try {
            URI uri = URI.create(value);
            return "spiffe".equals(uri.getScheme()) && uri.getHost() != null && uri.getPort() == -1
                    && uri.getUserInfo() == null && uri.getQuery() == null && uri.getFragment() == null
                    && uri.getPath() != null && !uri.getPath().isBlank();
        } catch (IllegalArgumentException exception) { return false; }
    }

    private static boolean canonicalUuid(String value) {
        try {
            UUID uuid = UUID.fromString(value);
            return value.length() == 36 && uuid.variant() == 2 && uuid.toString().equals(value);
        } catch (IllegalArgumentException exception) { return false; }
    }

    private static boolean token(String value, int max) {
        return !value.isBlank() && value.length() <= max
                && value.codePoints().noneMatch(code -> Character.isISOControl(code) || Character.isWhitespace(code));
    }

    private static <T> void values(List<T> values, Predicate<T> rule) {
        if (values.size() > 50 || values.stream().anyMatch(value -> value == null || !rule.test(value))) throw invalid();
    }

    static BackofficeProblem invalid() { return new BackofficeProblem(400, "INVALID_AUDIT_QUERY"); }
}
