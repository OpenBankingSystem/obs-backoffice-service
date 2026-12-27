package ua.obs.backoffice.application.context;

import static org.assertj.core.api.Assertions.*;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;

class BusinessRequestContextTest {
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void upstreamIdempotencyIsStableWithinEmployeeAndIsolatedBetweenEmployees() {
        var employee = UUID.randomUUID(); login(employee);
        var first = BusinessRequestContext.idempotencyKey("same-browser-key");
        assertThat(BusinessRequestContext.idempotencyKey("same-browser-key")).isEqualTo(first);
        login(UUID.randomUUID());
        assertThat(BusinessRequestContext.idempotencyKey("same-browser-key")).isNotEqualTo(first);
        assertThat(first).hasSize(75).startsWith("backoffice:");
    }

    @Test void idempotencyRejectsMalformedKeysAndMissingVerifiedEmployee() {
        login(UUID.randomUUID());
        for (var key : List.of("", " key", "key\n", "a".repeat(129), "../key", "кирилиця"))
            assertThatThrownBy(() -> BusinessRequestContext.idempotencyKey(key))
                    .isInstanceOfSatisfying(BackofficeProblem.class, failure -> assertThat(failure.httpStatus()).isEqualTo(400));
        SecurityContextHolder.clearContext();
        assertThatThrownBy(BusinessRequestContext::employeeId)
                .isInstanceOfSatisfying(BackofficeProblem.class, failure -> assertThat(failure.httpStatus()).isEqualTo(401));
    }

    private static void login(UUID id) {
        var principal = new BackofficePrincipal(id, "employee@example.test", "Employee", Set.of("ADMIN"), Instant.now(), "127.0.0.1");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, "secret", List.of()));
    }
}
