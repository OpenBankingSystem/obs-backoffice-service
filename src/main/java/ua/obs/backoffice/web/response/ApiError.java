package ua.obs.backoffice.web.response;

import java.util.Map;

public record ApiError(String code, String message, Map<String, String> errors) {
    public static ApiError of(String code) {
        return new ApiError(code, null, null);
    }

    public static ApiError validation(Map<String, String> errors) {
        return new ApiError("VALIDATION_FAILED", null, errors);
    }
}
