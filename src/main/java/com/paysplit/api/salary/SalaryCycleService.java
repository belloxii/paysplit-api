package com.paysplit.api.salary;

import com.paysplit.api.deposits.AllocationRunEntity;
import com.paysplit.api.deposits.DepositEntity;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.wallet.ManualAllocationRequest;
import com.paysplit.api.wallet.ManualAllocationResponse;
import com.paysplit.api.wallet.WalletService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SalaryCycleService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Africa/Lagos");
    private final AppUserRepository users;
    private final SalaryScheduleRepository schedules;
    private final SalaryCycleRepository cycles;
    private final WalletService wallets;

    public SalaryCycleService(AppUserRepository users, SalaryScheduleRepository schedules,
            SalaryCycleRepository cycles, WalletService wallets) {
        this.users = users; this.schedules = schedules; this.cycles = cycles; this.wallets = wallets;
    }

    @Transactional(readOnly = true)
    public SalaryScheduleResponse getSchedule(String email) {
        UUID userId = requireUser(email).getId();
        return schedules.findByUserId(userId).map(entity -> SalaryScheduleResponse.from(entity)).orElse(null);
    }

    @Transactional
    public SalaryScheduleResponse saveSchedule(String email, SalaryScheduleRequest request) {
        UUID userId = requireUser(email).getId();
        if (request.nextPayDate().isBefore(LocalDate.now(BUSINESS_ZONE)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Next salary date cannot be in the past.");
        SalaryScheduleEntity schedule = schedules.findByUserId(userId).orElseGet(() ->
                new SalaryScheduleEntity(userId, request.frequency(), request.nextPayDate(),
                        request.expectedAmountMinor(), request.active()));
        schedule.update(request.frequency(), request.nextPayDate(), request.expectedAmountMinor(), request.active());
        schedule.setNotes(request.notes());
        return SalaryScheduleResponse.from(schedules.save(schedule));
    }

    @Transactional(readOnly = true)
    public List<SalaryCycleResponse> history(String email) {
        UUID userId = requireUser(email).getId();
        return cycles.findAllByUserIdOrderByProcessedAtDesc(userId).stream()
                .map(SalaryCycleResponse::from).toList();
    }

    @Transactional
    public SalaryCycleResponse runNow(String email, String idempotencyKey, RunSalaryCycleRequest request) {
        AppUser user = requireUser(email);
        String key = validateKey(idempotencyKey);
        var existing = cycles.findByUserIdAndIdempotencyKey(user.getId(), key);
        if (existing.isPresent()) {
            if (existing.get().getAmountMinor() != request.amountMinor())
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This idempotency key was already used with a different salary-cycle amount.");
            return SalaryCycleResponse.from(existing.get());
        }
        SalaryScheduleEntity schedule = schedules.findByUserIdForUpdate(user.getId())
                .filter(SalaryScheduleEntity::isActive)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "Set up and activate your salary schedule before running a salary cycle."));
        existing = cycles.findByUserIdAndIdempotencyKey(user.getId(), key);
        if (existing.isPresent()) {
            if (existing.get().getAmountMinor() != request.amountMinor())
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This idempotency key was already used with a different salary-cycle amount.");
            return SalaryCycleResponse.from(existing.get());
        }
        ManualAllocationResponse allocation = wallets.executeManualAllocation(email,
                "salary-cycle:" + key, new ManualAllocationRequest(request.amountMinor()));
        SalaryCycleEntity cycle = new SalaryCycleEntity(user.getId(), schedule.getId(), null,
                allocation.id(), schedule.getNextPayDate(), "MANUAL", allocation.amountMinor(),
                allocation.totalAllocatedMinor(), allocation.remainingMinor(), allocation.status(), key);
        schedule.advanceNextPayDate();
        return SalaryCycleResponse.from(cycles.save(cycle));
    }

    @Transactional
    public void recordVerifiedDeposit(AppUser user, DepositEntity deposit, AllocationRunEntity run) {
        SalaryScheduleEntity schedule = schedules.findByUserIdForUpdate(user.getId())
                .filter(SalaryScheduleEntity::isActive).orElse(null);
        if (schedule == null) return;
        String key = "deposit:" + deposit.getId();
        if (cycles.findByUserIdAndIdempotencyKey(user.getId(), key).isPresent()) return;
        LocalDate paidDate = deposit.getReceivedAt().atZone(BUSINESS_ZONE).toLocalDate();
        LocalDate cycleDate = schedule.getNextPayDate();
        String status = run.getStatus();
        cycles.save(new SalaryCycleEntity(user.getId(), schedule.getId(), deposit.getId(), null,
                cycleDate, "VERIFIED_DEPOSIT", deposit.getAmountMinor(),
                run.getTotalAllocatedMinor(), run.getRemainingMinor(), status, key));
        while (!schedule.getNextPayDate().isAfter(paidDate.plusDays(7))) schedule.advanceNextPayDate();
    }

    private AppUser requireUser(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
    private String validateKey(String key) {
        if (key == null || key.isBlank() || key.length() > 160)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Idempotency-Key is required.");
        return key.trim();
    }
}