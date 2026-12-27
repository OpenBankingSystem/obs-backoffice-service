package ua.obs.backoffice.infrastructure.grpc.gateway;

import java.util.UUID;

import ua.obs.backoffice.domain.exception.BackofficeProblem;

final class CustomerRequestValidation {
    private CustomerRequestValidation() {
    }

    static String identifier(String value) {
        try {
            UUID id = UUID.fromString(value);
            if (!id.toString().equals(value) || id.variant() != 2 || id.version() != 7)
                throw new IllegalArgumentException();
            return id.toString();
        } catch (IllegalArgumentException e) {
            throw new BackofficeProblem(400, "INVALID_CUSTOMER_IDENTIFIER");
        }
    }

    static void pathValue(String supplied, String path) {
        if (!supplied.isEmpty() && !supplied.equals(path)) throw new BackofficeProblem(400, "PATH_BODY_MISMATCH");
    }
}
