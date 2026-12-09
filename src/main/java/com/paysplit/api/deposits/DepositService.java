package com.paysplit.api.deposits;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.allocation.AllocationCalculator;
import com.paysplit.api.allocation.AllocationPreview;
import com.paysplit.api.allocation.AllocationRuleInput;
import com.paysplit.api.rules.AllocationRuleEntity;
import com.paysplit.api.rules.AllocationRuleRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DepositService {
    private final AppUserRepository users;
    private final DepositRepository deposits;
    private final AllocationRuleRepository rules;
    private final AllocationRunRepository runs;
    private final AllocationEntryRepository entries;
    private final AllocationCalculator calculator;
    private final AuditEventService auditEvents;

    public DepositService(AppUserRepository users, DepositRepository deposits, AllocationRuleRepository rules,
            AllocationRunRepository runs, AllocationEntryRepository entries, AllocationCalculator calculator,
            AuditEventService auditEvents) {
        this.users=users; this.deposits=deposits; this.rules=rules; this.runs=runs;
        this.entries=entries; this.calculator=calculator; this.auditEvents=auditEvents;
    }

    @Transactional
    public DepositResponse simulate(String email, String idempotencyKey, SimulateDepositRequest request) {
        return createDeposit(email, idempotencyKey, request, false);
    }

    @Transactional
    public DepositResponse recordVerifiedDeposit(String email, String txRef, long amountMinor, String currency) {
        DepositResponse response=createDeposit(email, txRef, new SimulateDepositRequest(amountMinor, currency), true);
        return response;
    }

    private DepositResponse createDeposit(String email, String idempotencyKey, SimulateDepositRequest request, boolean verified) {
        AppUser user=requireUser(email);
        String key=validateIdempotencyKey(idempotencyKey);
        String fingerprint=fingerprint(user.getId(), request.amountMinor(), request.currency());
        var existing=deposits.findByUserIdAndIdempotencyKey(user.getId(), key);
        if(existing.isPresent()) {
            DepositEntity deposit=existing.get();
            if(!deposit.getPayloadFingerprint().equals(fingerprint))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This idempotency key was already used with a different deposit payload.");
            if(verified && !"SUCCESSFUL".equals(deposit.getStatus())) completeExisting(deposit, key);
            return toResponse(deposit);
        }

        List<AllocationRuleEntity> userRules=rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(user.getId());
        List<AllocationRuleInput> inputs=userRules.stream().map(rule -> new AllocationRuleInput(
            rule.getId().toString(), rule.getName(), rule.getType(), rule.getValue(), rule.getPriority(), rule.isEnabled())).toList();
        AllocationPreview preview;
        try { preview=calculator.preview(request.amountMinor(), inputs); }
        catch(IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage(), ex);
        }
        DepositEntity deposit=deposits.save(new DepositEntity(user.getId(), request.amountMinor(), request.currency(), key, fingerprint));
        AllocationRunEntity run=runs.save(new AllocationRunEntity(deposit.getId(), user.getId(),
            preview.totalAllocatedMinor(), preview.remainingMinor()));
        List<AllocationEntryEntity> newEntries=preview.allocations().stream().map(line -> new AllocationEntryEntity(
            run.getId(), UUID.fromString(line.ruleId()), line.name(), line.amountMinor(), request.currency())).toList();
        entries.saveAll(newEntries);
        if(verified) {
            deposit.markVerified(key); run.markCompleted(); newEntries.forEach(AllocationEntryEntity::markCompleted);
            auditEvents.record(user.getId(), "DEPOSIT", deposit.getId(), "DEPOSIT_CONFIRMED",
                Map.of("source","FLUTTERWAVE","txRef",key,"amountMinor",deposit.getAmountMinor(),"currency",deposit.getCurrency()));
        } else {
            auditEvents.record(user.getId(), "DEPOSIT", deposit.getId(), "DEPOSIT_SIMULATED",
                Map.of("amountMinor",deposit.getAmountMinor(),"currency",deposit.getCurrency(),
                    "totalAllocatedMinor",run.getTotalAllocatedMinor(),"remainingMinor",run.getRemainingMinor(),"source",deposit.getSource()));
        }
        return toResponse(deposit, run, newEntries);
    }

    private void completeExisting(DepositEntity deposit, String txRef) {
        deposit.markVerified(txRef);
        AllocationRunEntity run=runs.findByDepositId(deposit.getId())
            .orElseThrow(() -> new IllegalStateException("Deposit allocation record is missing."));
        run.markCompleted();
        entries.findAllByAllocationRunIdOrderByCreatedAtAsc(run.getId()).forEach(AllocationEntryEntity::markCompleted);
        auditEvents.record(deposit.getUserId(), "DEPOSIT", deposit.getId(), "DEPOSIT_CONFIRMED",
            Map.of("source","FLUTTERWAVE","txRef",txRef,"amountMinor",deposit.getAmountMinor(),"currency",deposit.getCurrency()));
    }

    @Transactional(readOnly=true)
    public List<DepositResponse> list(String email) {
        UUID userId=requireUser(email).getId();
        return deposits.findAllByUserIdOrderByReceivedAtDesc(userId).stream().map(this::toResponse).toList();
    }
    private DepositResponse toResponse(DepositEntity deposit) {
        AllocationRunEntity run=runs.findByDepositId(deposit.getId())
            .orElseThrow(() -> new IllegalStateException("Deposit allocation record is missing."));
        List<AllocationEntryEntity> allocationEntries=entries.findAllByAllocationRunIdOrderByCreatedAtAsc(run.getId());
        return toResponse(deposit,run,allocationEntries);
    }
    private DepositResponse toResponse(DepositEntity deposit, AllocationRunEntity run, List<AllocationEntryEntity> allocationEntries) {
        return new DepositResponse(deposit.getId(),deposit.getAmountMinor(),deposit.getCurrency(),deposit.getSource(),
            deposit.getStatus(),deposit.getReceivedAt(),run.getTotalAllocatedMinor(),run.getRemainingMinor(),
            allocationEntries.stream().map(DepositAllocationResponse::from).toList());
    }
    private AppUser requireUser(String email) {
        return users.findByEmailIgnoreCase(email).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
    private String validateIdempotencyKey(String key) {
        if(key==null || key.isBlank() || key.length()>160)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"A non-empty Idempotency-Key header of at most 160 characters is required.");
        return key.trim();
    }
    private String fingerprint(UUID userId,long amountMinor,String currency) {
        String payload=userId+":"+amountMinor+":"+currency;
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload.getBytes(StandardCharsets.UTF_8))); }
        catch(NoSuchAlgorithmException ex) { throw new IllegalStateException("SHA-256 is not available.",ex); }
    }
}
