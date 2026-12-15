package com.paysplit.api.admin;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/**
 * Returns actionable, non-sensitive reasons for administrator API conflicts.
 * Provider identity numbers and webhook payloads are never included.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = AdminController.class)
public class AdminApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(AdminApiExceptionHandler.class);

    public record AdminApiError(
            Instant timestamp, int status, String error, String code,
            String message, String path, String requestId) {}

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<AdminApiError> handleResponseStatus(
            ResponseStatusException exception, HttpServletRequest request) {
        HttpStatus status = HttpStatus.valueOf(exception.getStatusCode().value());
        String requestId = UUID.randomUUID().toString();
        String message = exception.getReason() == null
                ? status.getReasonPhrase() : exception.getReason();

        log.warn("Admin API request rejected: status={}, path={}, requestId={}, reason={}",
                status.value(), request.getRequestURI(), requestId, message);

        AdminApiError body = new AdminApiError(
                Instant.now(), status.value(), status.getReasonPhrase(),
                "ADMIN_REQUEST_REJECTED", message, request.getRequestURI(), requestId);
        return ResponseEntity.status(status).body(body);
    }
}
