package ua.obs.backoffice.web.exception;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.web.response.ApiError;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(ua.obs.backoffice.infrastructure.exception.AccessDependencyException.class)
    public ResponseEntity<ApiError> handleAuth(ua.obs.backoffice.infrastructure.exception.AccessDependencyException exception) {
        return ResponseEntity.status(exception.status()).body(ApiError.of(exception.code()));
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ApiError> handleDenied() {
        return ResponseEntity.status(403).body(ApiError.of("ACCESS_DENIED"));
    }

    @ExceptionHandler({org.springframework.web.method.annotation.HandlerMethodValidationException.class,
            org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.ServletRequestBindingException.class})
    public ResponseEntity<ApiError> handleMalformed() {
        return ResponseEntity.badRequest().body(ApiError.of("INVALID_REQUEST"));
    }

    @ExceptionHandler({org.springframework.web.multipart.support.MissingServletRequestPartException.class,
            org.springframework.web.multipart.MultipartException.class})
    public ResponseEntity<ApiError> handleMalformedUpload() {
        return ResponseEntity.badRequest().body(ApiError.of("INVALID_REQUEST"));
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> handleLargeUpload() {
        return ResponseEntity.status(413).body(ApiError.of("ATTACHMENT_TOO_LARGE"));
    }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<ApiError> handleMissing() {
        return ResponseEntity.status(404).body(ApiError.of("NOT_FOUND"));
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiError> handleMethod() {
        return ResponseEntity.status(405).body(ApiError.of("METHOD_NOT_ALLOWED"));
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleConflict() {
        return ResponseEntity.status(409).body(ApiError.of("CONFLICT"));
    }

    @ExceptionHandler(BackofficeProblem.class)
    public ResponseEntity<ApiError> handleBackofficeProblem(BackofficeProblem problem) {
        return ResponseEntity.status(problem.httpStatus()).body(ApiError.of(problem.code()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException exception) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (var error : exception.getBindingResult().getFieldErrors()) {
            errors.put(error.getField(), error.getDefaultMessage());
        }
        return ResponseEntity.badRequest().body(ApiError.validation(errors));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleIllegalArgument(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(ApiError.of("INVALID_REQUEST"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception exception) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiError.of("INTERNAL_ERROR"));
    }
}
