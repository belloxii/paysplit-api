package com.paysplit.api.config;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/**
 * Consistent, actionable API errors for forms and API clients.
 * Specialized admin/KYC advice classes retain their endpoint-specific responses.
 */
@Order(Ordered.LOWEST_PRECEDENCE)
@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    public record ApiErrorResponse(
            Instant timestamp,
            int status,
            String error,
            String code,
            String message,
            String path,
            String requestId,
            Map<String, String> fieldErrors) {}

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiErrorResponse> handleResponseStatus(
            ResponseStatusException exception, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
        if (status == null) status = HttpStatus.INTERNAL_SERVER_ERROR;
        String message = exception.getReason() == null
                ? defaultMessage(status) : exception.getReason();
        return respond(status, "REQUEST_REJECTED", message, Map.of(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(
            MethodArgumentNotValidException exception, HttpServletRequest request) {
        Map<String, String> fields = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors().forEach(error ->
                fields.putIfAbsent(error.getField(),
                        error.getDefaultMessage() == null ? "Check this value." : error.getDefaultMessage()));
        String message = fields.isEmpty()
                ? "Please check the information you entered and try again."
                : String.join(" ", fields.values());
        return respond(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", message, fields, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadableBody(
            HttpMessageNotReadableException exception, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "INVALID_REQUEST_BODY",
                "The submitted information is incomplete or incorrectly formatted. Review the form and try again.",
                Map.of(), request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataConflict(
            DataIntegrityViolationException exception, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, "DATA_CONFLICT",
                "This information conflicts with an existing record. Refresh the page and review your entries.",
                Map.of(), request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(
            Exception exception, HttpServletRequest request) {
        String requestId = UUID.randomUUID().toString();
        log.error("Unexpected API failure: method={}, path={}, requestId={}",
                request.getMethod(), request.getRequestURI(), requestId, exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new ApiErrorResponse(
                Instant.now(), 500, "Internal Server Error", "INTERNAL_ERROR",
                "PaySplit could not complete this request. Please try again. If the problem continues, contact support with reference "
                        + requestId + ".",
                request.getRequestURI(), requestId, Map.of()));
    }

    private ResponseEntity<ApiErrorResponse> respond(HttpStatus status, String code, String message,
            Map<String, String> fieldErrors, HttpServletRequest request) {
        String requestId = UUID.randomUUID().toString();
        if (status.is5xxServerError()) {
            log.warn("API request failed: status={}, method={}, path={}, requestId={}, message={}",
                    status.value(), request.getMethod(), request.getRequestURI(), requestId, message);
        }
        return ResponseEntity.status(status).body(new ApiErrorResponse(
                Instant.now(), status.value(), status.getReasonPhrase(), code, message,
                request.getRequestURI(), requestId, fieldErrors));
    }

    private String defaultMessage(HttpStatus status) {
        return switch (status) {
            case BAD_REQUEST -> "Please check the information you entered and try again.";
            case UNAUTHORIZED -> "Your session has expired or your credentials are incorrect. Please sign in again.";
            case FORBIDDEN -> "You do not have permission to perform this action.";
            case NOT_FOUND -> "The requested information could not be found.";
            case CONFLICT -> "This action conflicts with an existing record. Review your entries and try again.";
            case TOO_MANY_REQUESTS -> "Too many attempts. Please wait a moment and try again.";
            default -> status.is5xxServerError()
                    ? "PaySplit is temporarily unavailable. Please try again."
                    : "PaySplit could not complete this request. Please try again.";
        };
    }
}
