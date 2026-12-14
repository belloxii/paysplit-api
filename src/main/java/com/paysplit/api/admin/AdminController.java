package com.paysplit.api.admin;

import com.paysplit.api.payments.PaymentIntentResponse;

import java.util.UUID;
import java.time.LocalDate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {
    private final AdminService admin;
    private final AdminKycReviewService kycReviews;
    private final AmlEnforcementSettingsService amlSettings;

    public AdminController(AdminService admin, AdminKycReviewService kycReviews,
            AmlEnforcementSettingsService amlSettings) {
        this.admin = admin;
        this.kycReviews = kycReviews;
        this.amlSettings = amlSettings;
    }


    @GetMapping("/settings/kyc-aml")
    public AmlEnforcementSettingsService.Settings getKycAmlSettings(
            @AuthenticationPrincipal UserDetails principal) {
        return amlSettings.get(principal.getUsername());
    }

    @org.springframework.web.bind.annotation.PutMapping("/settings/kyc-aml")
    public AmlEnforcementSettingsService.Settings updateKycAmlSettings(
            @AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody KycAmlEnforcementRequest request) {
        return amlSettings.update(principal.getUsername(), request.amlEnforcementEnabled());
    }

    public record KycAmlEnforcementRequest(@NotNull Boolean amlEnforcementEnabled) {}

    @GetMapping("/kyc/reviews")
    public AdminKycReviewService.ReviewPage pendingKycReviews(
            @AuthenticationPrincipal UserDetails principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return kycReviews.pendingReviews(principal.getUsername(), page, size);
    }

    @PostMapping("/kyc/reviews/{sessionId}/decision")
    @ResponseStatus(HttpStatus.OK)
    public AdminKycReviewService.ReviewDecision decideKycReview(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID sessionId,
            @Valid @RequestBody KycReviewDecisionRequest request) {
        return kycReviews.decide(principal.getUsername(), sessionId, request.decision(), request.reason());
    }

    @PostMapping("/kyc/reviews/{sessionId}/aml-clearance")
    @ResponseStatus(HttpStatus.OK)
    public AdminKycReviewService.AmlClearanceResult clearKycAmlAfterReview(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID sessionId,
            @Valid @RequestBody KycAmlClearanceRequest request) {
        return kycReviews.clearAmlAfterReview(principal.getUsername(), sessionId, request.reason());
    }

    public record KycAmlClearanceRequest(@NotBlank @Size(max = 1000) String reason) {}

    @PostMapping("/users/{userId}/kyc/revoke")
    @ResponseStatus(HttpStatus.OK)
    public AdminKycReviewService.RevocationResult revokeKycApproval(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID userId,
            @Valid @RequestBody KycRevocationRequest request) {
        return kycReviews.revokeApproval(principal.getUsername(), userId, request.reason());
    }

    public record KycRevocationRequest(@NotBlank @Size(max = 1000) String reason) {}

    public record KycReviewDecisionRequest(
            @NotBlank @Pattern(regexp = "(?i)^(APPROVE|REJECT)$") String decision,
            @NotBlank @Size(max = 1000) String reason) {}


    @PostMapping("/salary-payins")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentIntentResponse initiateSalaryPayIn(
            @AuthenticationPrincipal UserDetails principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody AdminSalaryPayInRequest request) {
        return admin.initiateSalaryPayIn(principal.getUsername(), request.userId(),
                idempotencyKey, request.amountMinor());
    }

    public record AdminSalaryPayInRequest(@NotNull UUID userId, @Min(100) long amountMinor) {}



    @GetMapping("/salary-payins/verify")
    public PaymentIntentResponse verifySalaryPayIn(
            @AuthenticationPrincipal UserDetails principal,
            @RequestParam String txRef,
            @RequestParam long transactionId) {
        return admin.verifyAdminSalaryPayIn(principal.getUsername(), txRef, transactionId);
    }

    @GetMapping("/salary-payins")
    public AdminService.AdminSalaryPayInPage salaryPayIns(
            @AuthenticationPrincipal UserDetails principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return admin.adminSalaryPayIns(principal.getUsername(), page, size);
    }

    @GetMapping("/access")
    public AdminService.AdminAccess access(@AuthenticationPrincipal UserDetails principal) {
        return admin.verifyAccess(principal.getUsername());
    }

    @GetMapping("/overview")
    public AdminService.Overview overview(@AuthenticationPrincipal UserDetails principal) {
        return admin.overview(principal.getUsername());
    }


    @GetMapping("/salary-deposits")
    public AdminService.RecentSalaryPaymentPage salaryDeposits(
            @AuthenticationPrincipal UserDetails principal,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return admin.salaryDeposits(principal.getUsername(), query, status, from, to, page, size);
    }

    @GetMapping("/salary-deposits/{depositId}")
    public AdminService.SalaryDepositDetail salaryDepositDetail(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID depositId) {
        return admin.salaryDepositDetail(principal.getUsername(), depositId);
    }

    @GetMapping("/users")
    public AdminService.UserPage users(
            @AuthenticationPrincipal UserDetails principal,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return admin.users(principal.getUsername(), query, status, page, size);
    }

    @GetMapping("/users/{userId}/wallet-activity")
    public AdminService.WalletActivityPage userWalletActivity(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID userId,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(required = false) String entryType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return admin.userWalletActivity(principal.getUsername(), userId, query, entryType, page, size);
    }

    @GetMapping("/users/{userId}")
    public AdminService.UserDetail user(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID userId) {
        return admin.userDetail(principal.getUsername(), userId);
    }

    @GetMapping("/payments")
    public AdminService.PaymentIntentPage payments(
            @AuthenticationPrincipal UserDetails principal,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return admin.paymentOperations(principal.getUsername(), status, query, from, to, page, size);
    }

    @GetMapping("/payments/reconciliation")
    public AdminService.ReconciliationOverview reconciliation(
            @AuthenticationPrincipal UserDetails principal) {
        return admin.reconciliationOverview(principal.getUsername());
    }

    @PostMapping("/payments/{intentId}/reconcile")
    public AdminService.PaymentOperation reconcile(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable UUID intentId) {
        return admin.reconcilePayment(principal.getUsername(), intentId);
    }
}
