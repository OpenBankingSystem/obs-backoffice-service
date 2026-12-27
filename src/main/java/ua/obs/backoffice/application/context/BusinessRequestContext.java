package ua.obs.backoffice.application.context;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;

public final class BusinessRequestContext {
    private BusinessRequestContext() {}

    public static UUID employeeId() { return principal().employeeId(); }

    public static BackofficePrincipal principal() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof BackofficePrincipal principal))
            throw new BackofficeProblem(401, "AUTHENTICATION_REQUIRED");
        return principal;
    }

    /** Upstream idempotency is scoped to the verified employee, never a submitted actor. */
    public static String idempotencyKey(String submitted) {
        if (submitted == null || !submitted.matches("[A-Za-z0-9._:-]{1,128}"))
            throw new BackofficeProblem(400, "INVALID_IDEMPOTENCY_KEY");
        try {
            var input = employeeId() + ":" + submitted;
            return "backoffice:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
