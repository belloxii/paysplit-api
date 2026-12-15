package com.paysplit.api.kyc;

import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import jakarta.servlet.http.HttpServletRequest;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = KycSessionController.class)
public class KycExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(KycExceptionHandler.class);

    public record KycErrorResponse(
            Instant timestamp,
            int status,
            String error,
            String code,
            String message,
            String path,
            String requestId) {}

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<KycErrorResponse> handleResponseStatus(
            ResponseStatusException exception, HttpServletRequest request) {
        HttpStatus status = HttpStatus.valueOf(exception.getStatusCode().value());
        String requestId = UUID.randomUUID().toString();
        String message = exception.getReason() == null ? status.getReasonPhrase() : exception.getReason();
        String code = status == HttpStatus.SERVICE_UNAVAILABLE
                ? "KYC_CONFIGURATION_OR_DEPENDENCY_UNAVAILABLE"
                : "KYC_REQUEST_REJECTED";

        log.warn("KYC request rejected: status={}, path={}, requestId={}, reason={}",
                status.value(), request.getRequestURI(), requestId, message);

        return ResponseEntity.status(status).body(error(status, code, message, request, requestId));
    }

    @ExceptionHandler({DataAccessResourceFailureException.class, CannotCreateTransactionException.class})
    public ResponseEntity<KycErrorResponse> handleDatabaseUnavailable(
            Exception exception, HttpServletRequest request) {
        String requestId = UUID.randomUUID().toString();
        log.error("KYC database unavailable: path={}, requestId={}",
                request.getRequestURI(), requestId, exception);
        HttpStatus status = HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(status).body(error(status, "KYC_DATABASE_UNAVAILABLE",
                "The database is temporarily unavailable while processing your KYC session. Check the database connection and backend logs.",
                request, requestId));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<KycErrorResponse> handleUnexpected(
            Exception exception, HttpServletRequest request) {
        String requestId = UUID.randomUUID().toString();
        log.error("Unexpected KYC endpoint failure: path={}, requestId={}",
                request.getRequestURI(), requestId, exception);
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        return ResponseEntity.status(status).body(error(status, "KYC_INTERNAL_ERROR",
                "An unexpected backend error occurred while processing the KYC session. Use the requestId to locate the full exception in the backend logs.",
                request, requestId));
    }

    private KycErrorResponse error(HttpStatus status, String code, String message,
            HttpServletRequest request, String requestId) {
        return new KycErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(),
                code, message, request.getRequestURI(), requestId);
    }
}
