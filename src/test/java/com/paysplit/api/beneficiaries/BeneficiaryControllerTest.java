package com.paysplit.api.beneficiaries;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.server.ResponseStatusException;

class BeneficiaryControllerTest {
    @Test
    void resolveReturnsSafeServiceReasonInStructuredErrorResponse() {
        BeneficiaryService service = mock(BeneficiaryService.class);
        BeneficiaryController controller = new BeneficiaryController(service);
        UserDetails principal = User.withUsername("user@example.com")
                .password("unused")
                .roles("USER")
                .build();
        ResolveBeneficiaryRequest request = new ResolveBeneficiaryRequest("044", "0123456789");
        String safeReason = "Flutterwave rejected the bank or account details. Flutterwave: Account not found.";

        when(service.resolve(principal.getUsername(), request)).thenThrow(
                new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, safeReason));

        ResponseEntity<?> response = controller.resolve(principal, request);

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
        Map<?, ?> body = assertInstanceOf(Map.class, response.getBody());
        assertEquals(422, body.get("status"));
        assertEquals("Unprocessable Entity", body.get("error"));
        assertEquals(safeReason, body.get("message"));
        assertEquals(safeReason, body.get("detail"));
        assertEquals("/api/v1/beneficiaries/resolve", body.get("path"));
    }

    @Test
    void resolveUsesGenericSafeMessageWhenExceptionHasNoReason() {
        BeneficiaryService service = mock(BeneficiaryService.class);
        BeneficiaryController controller = new BeneficiaryController(service);
        UserDetails principal = User.withUsername("user@example.com")
                .password("unused")
                .roles("USER")
                .build();
        ResolveBeneficiaryRequest request = new ResolveBeneficiaryRequest("044", "0123456789");

        when(service.resolve(principal.getUsername(), request)).thenThrow(
                new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY));

        ResponseEntity<?> response = controller.resolve(principal, request);

        Map<?, ?> body = assertInstanceOf(Map.class, response.getBody());
        assertEquals("PaySplit could not resolve this beneficiary. Please retry.", body.get("message"));
    }
}
