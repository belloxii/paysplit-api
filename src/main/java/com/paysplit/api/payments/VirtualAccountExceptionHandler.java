package com.paysplit.api.payments;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/** Returns the reason for a rejected account request, so the user can act on it. */
@RestControllerAdvice(assignableTypes = VirtualAccountController.class)
public class VirtualAccountExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(VirtualAccountExceptionHandler.class);

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handle(ResponseStatusException exception) {
        int status = exception.getStatusCode().value();
        String message = exception.getReason() == null ? "The account request was rejected." : exception.getReason();
        log.warn("Virtual account request rejected: status={}, reason={}", status, message);
        return ResponseEntity.status(status).body(Map.of("status", status, "message", message));
    }
}
