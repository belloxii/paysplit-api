package com.paysplit.api.kyc;

import com.fasterxml.jackson.databind.JsonNode;
import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.beneficiaries.BeneficiaryDataCrypto;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.notifications.NotificationService;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DojahKycService {
    private static final Logger log = LoggerFactory.getLogger(DojahKycService.class);
    private static final Set<String> ACTIVE_STATUSES = Set.of("IN_PROGRESS", "PENDING");
    private final AppUserRepository users;
    private final KycSessionRepository sessions;
    private final AuditEventService auditEvents;
    private final NotificationService notifications;
    private final BeneficiaryDataCrypto dataCrypto;
    private final String widgetId;
    private final String appId;
    private final String publicKey;
    @Value("${app.dojah.nin-widget-id:}") private String ninWidgetId = "";
    @Value("${app.dojah.bvn-widget-id:}") private String bvnWidgetId = "";

    public DojahKycService(AppUserRepository users, KycSessionRepository sessions,
            AuditEventService auditEvents,
            NotificationService notifications,
            BeneficiaryDataCrypto dataCrypto,
            @Value("${app.dojah.widget-id:}") String widgetId,
            @Value("${app.dojah.app-id:}") String appId,
            @Value("${app.dojah.public-key:}") String publicKey) {
        this.users = users; this.sessions = sessions; this.auditEvents = auditEvents; this.notifications = notifications; this.dataCrypto = dataCrypto;
        this.widgetId = widgetId; this.appId = appId; this.publicKey = publicKey;
    }

    @Transactional
    public KycSessionResponse startOrResume(String email, String identityType, String identityNumber, boolean consent) {
        String normalizedType = identityType == null ? "" : identityType.trim().toUpperCase(java.util.Locale.ROOT);
        if (!Set.of("NIN", "BVN").contains(normalizedType)
                || identityNumber == null || !identityNumber.matches("[0-9]{11}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Choose NIN or BVN and provide a valid 11-digit identity number.");
        }
        if (!consent) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Consent is required before processing your identity information.");
        }
        identityType = normalizedType;
        AppUser user = requireUser(email);
        KycSessionEntity newest = sessions.findFirstByUserIdOrderByCreatedAtDesc(user.getId()).orElse(null);
        if (newest != null && "NEEDS_REVIEW".equals(newest.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Your verification is awaiting manual review. You cannot start another one yet.");
        }
        if (newest != null && "APPROVED".equals(newest.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Your identity verification is already approved. Contact support if your identity details need to change.");
        }
        KycSessionEntity session = sessions
                .findFirstByUserIdAndStatusInOrderByCreatedAtDesc(user.getId(), ACTIVE_STATUSES)
                .orElseGet(() -> {
                    KycSessionEntity latest = sessions.findFirstByUserIdOrderByCreatedAtDesc(user.getId()).orElse(null);
                    if (latest != null && "APPROVED".equals(latest.getStatus())) return latest;
                    String reference = "PSKYC-" + UUID.randomUUID();
                    KycSessionEntity created = sessions.save(new KycSessionEntity(user.getId(), reference));
                    auditEvents.record(user.getId(), "KYC", created.getId(), "KYC_SESSION_STARTED",
                            java.util.Map.of("provider", "DOJAH", "referenceId", reference));
                    return created;
                });
        requireConfigured(identityType);
        if (session.isIdentityCaptured()) {
            if (!identityType.equalsIgnoreCase(session.getCapturedIdentityType())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This verification session already captured a different identity type. Complete or reject the existing session before starting another verification.");
            }
            String existingEncrypted = session.getEncryptedIdentityNumber();
            if (existingEncrypted == null || existingEncrypted.isBlank()
                    || !MessageDigest.isEqual(dataCrypto.decrypt(existingEncrypted).getBytes(StandardCharsets.UTF_8),
                            identityNumber.getBytes(StandardCharsets.UTF_8))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This verification session already contains a different identity number. The captured identity cannot be replaced.");
            }
        } else {
            session.captureIdentity(dataCrypto.encrypt(identityNumber), identityType, consent);
        }
        return KycSessionResponse.from(session, widgetIdFor(identityType), appId, publicKey);
    }

    @Transactional(readOnly = true)
    public KycSessionResponse current(String email) {
        AppUser user = requireUser(email);
        KycSessionEntity session = sessions.findFirstByUserIdOrderByCreatedAtDesc(user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No KYC session found."));
        String identityType = session.isIdentityCaptured() ? session.getCapturedIdentityType() : "BVN";
        String sessionWidgetId = "";
        if ("IN_PROGRESS".equals(session.getStatus()) || "PENDING".equals(session.getStatus())) {
            requireConfigured(identityType);
            sessionWidgetId = widgetIdFor(identityType);
        }
        return KycSessionResponse.from(session, sessionWidgetId, appId, publicKey);
    }

    @Transactional
    public void processWebhook(JsonNode payload) {
        String referenceId = payload.path("reference_id").asText("");
        String providerStatus = payload.path("verification_status").asText("");
        if (referenceId.isBlank() || providerStatus.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dojah webhook is missing its reference or status.");
        }
        if (referenceId.length() > 100 || providerStatus.length() > 40) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dojah webhook reference or status is invalid.");
        }
        // Serialize provider callbacks with each other and with administrator review.
        KycSessionEntity session = sessions.findByReferenceIdForUpdate(referenceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "KYC reference was not found."));
        // Terminal outcomes are immutable. In particular, a delayed provider callback
        // must never overwrite an administrator's manual approval or rejection.
        if (isTerminal(session.getStatus())) return;
        String idType = payload.path("id_type").asText(null);
        String nextStatus;
        switch (providerStatus.toLowerCase()) {
            case "ongoing" -> nextStatus = "IN_PROGRESS";
            case "pending" -> nextStatus = "PENDING";
            case "failed" -> nextStatus = "FAILED";
            case "abandoned" -> nextStatus = "ABANDONED";
            case "completed" -> nextStatus = passesAllChecks(payload) ? "APPROVED" : "NEEDS_REVIEW";
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported Dojah verification status.");
        }
        Boolean overallStatus = booleanValue(payload.path("status"));
        Boolean amlStatus = booleanValue(payload.path("aml").path("status"));
        Boolean identityPassed = identityChecksPassed(payload.path("data"));
        Boolean livenessPassed = booleanValue(payload.path("data").path("selfie").path("status"));
        // Provider callbacks can be delayed or delivered out of order. Do not let an
        // older "ongoing" event mutate identity evidence after the session reached PENDING.
        if (!mayAdvance(session.getStatus(), nextStatus)) return;
        Boolean identityMatchesDojah = compareIdentityFromWebhook(payload, idType, session);
        if (identityMatchesDojah != null) session.recordIdentityWebhookMatch(identityMatchesDojah);
        // A completed widget flow is not enough to auto-approve: the captured NIN/BVN
        // must also match the identity evidence returned by Dojah. Missing or mismatched
        // evidence is routed to manual review instead of granting payout access.
        if ("completed".equalsIgnoreCase(providerStatus) && "APPROVED".equals(nextStatus)
                && !Boolean.TRUE.equals(identityMatchesDojah)) {
            nextStatus = "NEEDS_REVIEW";
        }
        session.updateProviderSummary(providerStatus, idType, overallStatus,
                amlStatus, identityPassed, livenessPassed);

        if (!session.getStatus().equals(nextStatus)) {
            session.updateStatus(nextStatus);
            String notificationBody = "Your Dojah verification status is now "
                    + nextStatus.replace("_", " ").toLowerCase() + ".";
            if (List.of("APPROVED", "NEEDS_REVIEW", "FAILED", "ABANDONED").contains(nextStatus)) {
                notifications.createTransactional(session.getUserId(), "KYC",
                        "Identity verification update", notificationBody);
            } else {
                notifications.create(session.getUserId(), "KYC",
                        "Identity verification update", notificationBody);
            }
            auditEvents.record(session.getUserId(), "KYC", session.getId(), "KYC_STATUS_UPDATED",
                    java.util.Map.of("provider", "DOJAH", "status", nextStatus,
                            "providerStatus", providerStatus,
                            "idType", String.valueOf(idType),
                            "overallStatus", String.valueOf(overallStatus),
                            "amlStatus", String.valueOf(amlStatus),
                            "identityChecksPassed", String.valueOf(identityPassed),
                            "livenessPassed", String.valueOf(livenessPassed)));
        }
    }



    /**
     * Compare the selected identity number against matching identity fields in
     * Dojah's webhook. The candidate value is only handled in memory.
     */
    private Boolean compareIdentityFromWebhook(JsonNode payload, String providerIdType, KycSessionEntity session) {
        String encrypted = session.getEncryptedIdentityNumber();
        if (encrypted == null || encrypted.isBlank()) return null;
        String selectedType = session.getCapturedIdentityType();
        if (providerIdType != null && !providerIdType.isBlank()
                && !selectedType.equalsIgnoreCase(providerIdType)) return false;
        String captured = dataCrypto.decrypt(encrypted);
        List<String> candidates = new ArrayList<>();
        collectIdentityCandidates(payload, selectedType, candidates);
        if (candidates.isEmpty()) return null;
        for (String candidate : candidates) {
            if (candidate != null && MessageDigest.isEqual(
                    captured.getBytes(StandardCharsets.UTF_8),
                    candidate.replaceAll("\\s+", "").getBytes(StandardCharsets.UTF_8))) return true;
        }
        return false;
    }

    private void collectIdentityCandidates(JsonNode node, String identityType, List<String> candidates) {
        if (node == null) return;
        if (node.isObject()) {
            var fields = node.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                String key = field.getKey().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
                JsonNode value = field.getValue();
                boolean typedKey = "NIN".equals(identityType)
                        ? Set.of("nin", "ninnumber", "ninno", "nationalidentificationnumber", "nationalidnumber").contains(key)
                        : Set.of("bvn", "bvnnumber", "bankverificationnumber", "bankverificationno").contains(key);
                boolean genericIdKey = identityType.equalsIgnoreCase("NIN")
                        ? Set.of("idnumber", "documentnumber", "governmentidnumber").contains(key)
                        : Set.of("idnumber", "documentnumber", "governmentidnumber").contains(key);
                if ((typedKey || genericIdKey) && value.isValueNode()) {
                    String candidate = value.asText("").replaceAll("\\s+", "");
                    if (candidate.matches("[0-9]{11}")) candidates.add(candidate);
                } else if (value.isContainerNode()) {
                    collectIdentityCandidates(value, identityType, candidates);
                }
            }
        } else if (node.isArray()) {
            node.forEach(child -> collectIdentityCandidates(child, identityType, candidates));
        }
    }

    private Boolean booleanValue(JsonNode node) {
        return node != null && node.isBoolean() ? node.asBoolean() : null;
    }

    private Boolean identityChecksPassed(JsonNode data) {
        if (data == null || !data.isObject() || data.isEmpty()) return null;
        boolean foundIdentityCheck = false;
        var fields = data.fields();
        while (fields.hasNext()) {
            var field = fields.next();
            if ("selfie".equals(field.getKey())) continue;
            JsonNode check = field.getValue();
            // Dojah may include scalar identity metadata beside check objects.
            // Only verification-check objects participate in pass/fail evaluation.
            if (!check.isObject() || !check.has("status")) continue;
            foundIdentityCheck = true;
            JsonNode status = check.path("status");
            if (!status.isBoolean() || !status.asBoolean()) return false;
        }
        return foundIdentityCheck;
    }

    /**
     * Dojah's completed event means the widget flow finished, not that every
     * compliance decision passed. Approve only when the overall result, AML
     * screening, and every returned verification check explicitly pass.
     * Missing or malformed compliance fields fail closed to NEEDS_REVIEW.
     */
    private boolean passesAllChecks(JsonNode payload) {
        if (!payload.path("status").isBoolean() || !payload.path("status").asBoolean()) {
            return false;
        }

        JsonNode aml = payload.path("aml");
        if (!aml.isObject() || !aml.path("status").isBoolean() || !aml.path("status").asBoolean()) {
            return false;
        }

        JsonNode data = payload.path("data");
        if (!data.isObject() || data.isEmpty()
                || !Boolean.TRUE.equals(identityChecksPassed(data))
                || !Boolean.TRUE.equals(booleanValue(data.path("selfie").path("status")))) {
            return false;
        }

        Iterator<JsonNode> checks = data.elements();
        while (checks.hasNext()) {
            JsonNode check = checks.next();
            // Ignore scalar metadata such as returned identity numbers; every actual
            // check object must expose an explicit successful boolean status.
            if (!check.isObject() || !check.has("status")) continue;
            if (!check.path("status").isBoolean() || !check.path("status").asBoolean()) return false;
        }
        return true;
    }

    private boolean mayAdvance(String current, String next) {
        if (current == null) return false;
        if (current.equals(next)) return true;
        if ("IN_PROGRESS".equals(current)) {
            return Set.of("PENDING", "APPROVED", "NEEDS_REVIEW", "FAILED", "ABANDONED").contains(next);
        }
        if ("PENDING".equals(current)) {
            return Set.of("APPROVED", "NEEDS_REVIEW", "FAILED", "ABANDONED").contains(next);
        }
        return false;
    }

    private boolean isTerminal(String status) {
        return Set.of("APPROVED", "NEEDS_REVIEW", "REJECTED", "FAILED", "ABANDONED").contains(status);
    }

    private AppUser requireUser(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private String widgetIdFor(String identityType) {
        if ("NIN".equalsIgnoreCase(identityType)) return ninWidgetId;
        if ("BVN".equalsIgnoreCase(identityType)) return bvnWidgetId.isBlank() ? widgetId : bvnWidgetId;
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported identity type for Dojah.");
    }

    private void requireConfigured(String identityType) {
        List<String> missing = new ArrayList<>();
        if (widgetIdFor(identityType).isBlank()) {
            missing.add("NIN".equalsIgnoreCase(identityType) ? "DOJAH_NIN_WIDGET_ID" : "DOJAH_BVN_WIDGET_ID");
        }
        if (appId.isBlank()) missing.add("DOJAH_APP_ID");
        if (publicKey.isBlank()) missing.add("DOJAH_PUBLIC_KEY");

        if (!missing.isEmpty()) {
            log.error("Cannot start KYC session: missing Dojah configuration properties {}", missing);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Dojah KYC is not configured. Missing environment variable(s): "
                            + String.join(", ", missing)
                            + ". Add them to the backend .env or runtime environment, then restart the API.");
        }
    }
}
