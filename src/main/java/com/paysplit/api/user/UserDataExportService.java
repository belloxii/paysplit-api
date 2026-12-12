package com.paysplit.api.user;

import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.beneficiaries.BeneficiaryDataCrypto;
import com.paysplit.api.beneficiaries.BeneficiaryRepository;
import com.paysplit.api.deposits.DepositRepository;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.notifications.NotificationPreferenceEntity;
import com.paysplit.api.notifications.NotificationPreferenceRepository;
import com.paysplit.api.payments.VirtualAccountEntity;
import com.paysplit.api.payments.VirtualAccountRepository;
import com.paysplit.api.rules.AllocationRuleRepository;
import com.paysplit.api.salary.SalaryScheduleRepository;
import com.paysplit.api.transfers.TransferRepository;
import com.paysplit.api.wallet.WalletAccountRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserDataExportService {
    private final AppUserRepository users;
    private final WalletAccountRepository wallets;
    private final BeneficiaryRepository beneficiaries;
    private final BeneficiaryDataCrypto beneficiaryCrypto;
    private final AllocationRuleRepository rules;
    private final DepositRepository deposits;
    private final TransferRepository transfers;
    private final SalaryScheduleRepository salarySchedules;
    private final KycSessionRepository kyc;
    private final VirtualAccountRepository virtualAccounts;
    private final NotificationPreferenceRepository notificationPreferences;
    private final AuditEventService audit;

    public UserDataExportService(AppUserRepository users, WalletAccountRepository wallets,
            BeneficiaryRepository beneficiaries, BeneficiaryDataCrypto beneficiaryCrypto,
            AllocationRuleRepository rules, DepositRepository deposits, TransferRepository transfers,
            SalaryScheduleRepository salarySchedules, KycSessionRepository kyc,
            VirtualAccountRepository virtualAccounts, NotificationPreferenceRepository notificationPreferences,
            AuditEventService audit) {
        this.users = users;
        this.wallets = wallets;
        this.beneficiaries = beneficiaries;
        this.beneficiaryCrypto = beneficiaryCrypto;
        this.rules = rules;
        this.deposits = deposits;
        this.transfers = transfers;
        this.salarySchedules = salarySchedules;
        this.kyc = kyc;
        this.virtualAccounts = virtualAccounts;
        this.notificationPreferences = notificationPreferences;
        this.audit = audit;
    }

    @Transactional
    public UserDataExport export(String email) {
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        List<WalletExport> walletData = wallets.findAllByUserIdOrderByCreatedAtAsc(user.getId()).stream()
                .map(wallet -> new WalletExport(wallet.getId(), wallet.getName(), wallet.getType(),
                        wallet.getCurrency(), wallet.getBalanceMinor(), wallet.getCreatedAt(), wallet.getUpdatedAt()))
                .toList();
        List<BeneficiaryExport> beneficiaryData = beneficiaries
                .findAllByUserIdOrderByCreatedAtDesc(user.getId()).stream()
                .map(item -> new BeneficiaryExport(item.getId(), item.getBankCode(), item.getBankName(),
                        item.getAccountName(), beneficiaryCrypto.decrypt(item.getAccountNumberEncrypted()),
                        item.getCreatedAt()))
                .toList();
        List<RuleExport> ruleData = rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(user.getId()).stream()
                .map(rule -> new RuleExport(rule.getId(), rule.getName(), rule.getType().name(),
                        rule.getValue(), rule.getCurrency(), rule.getPriority(), rule.isEnabled(),
                        rule.getDestinationType(), rule.getDestinationReference(), rule.getCreatedAt()))
                .toList();
        List<DepositExport> depositData = deposits.findAllByUserIdOrderByReceivedAtDesc(user.getId()).stream()
                .map(item -> new DepositExport(item.getId(), item.getAmountMinor(), item.getCurrency(),
                        item.getSource(), item.getExternalReference(), item.getStatus(), item.getReceivedAt()))
                .toList();
        List<TransferExport> transferData = transfers.findAllByUserIdOrderByCreatedAtDesc(user.getId()).stream()
                .map(item -> new TransferExport(item.getId(), item.getBeneficiaryId(), item.getWalletAccountId(),
                        item.getAmountMinor(), item.getCurrency(), item.getReference(), item.getStatus(),
                        item.getNarration(), item.getProviderTransferId(), item.getCreatedAt(), item.getUpdatedAt()))
                .toList();
        SalaryExport salary = salarySchedules.findByUserId(user.getId())
                .map(item -> new SalaryExport(item.getFrequency(), item.getNextPayDate(),
                        item.getExpectedAmountMinor(), item.isActive(), item.getNotes(),
                        item.getCreatedAt(), item.getUpdatedAt())).orElse(null);
        SalaryAccountExport salaryAccount = virtualAccounts
                .findFirstByUserIdAndAccountTypeOrderByCreatedAtDesc(user.getId(), "STATIC")
                .map(item -> new SalaryAccountExport(item.getBankName(), item.getAccountNumber(),
                        item.getAccountType(), item.getStatus(), item.getTxRef())).orElse(null);
        NotificationPreferenceEntity preference = notificationPreferences.findById(user.getId()).orElse(null);
        NotificationPreferencesExport notificationSettings = preference == null
                ? new NotificationPreferencesExport(true, false, false)
                : new NotificationPreferencesExport(preference.isInAppEnabled(),
                        preference.isEmailEnabled(), preference.isSmsEnabled());
        KycExport verification = kyc.findFirstByUserIdOrderByCreatedAtDesc(user.getId())
                .map(item -> new KycExport(item.getReferenceId(), item.getStatus(), item.getCreatedAt(),
                        item.getCompletedAt(), item.getReviewedAt(), item.getReviewedBy(), item.getReviewReason(), item.getProviderStatus(), item.getIdType(),
                        item.getProviderOverallStatus(), item.getAmlStatus(), item.getIdentityChecksPassed(),
                        item.getLivenessPassed())).orElse(null);

        audit.record(user.getId(), "USER", user.getId(), "USER_DATA_EXPORTED",
                Map.of("walletCount", walletData.size(), "beneficiaryCount", beneficiaryData.size(),
                        "ruleCount", ruleData.size(), "depositCount", depositData.size(),
                        "transferCount", transferData.size()));

        return new UserDataExport(Instant.now(),
                new ProfileExport(user.getId(), user.getAccountId(), user.getFullName(), user.getEmail(),
                        user.getPhone(), user.getCountryCode(), user.getCurrency(), user.getEmployerName(),
                        user.isEmailVerified(), user.getCreatedAt()),
                verification, salary, salaryAccount, notificationSettings, walletData, beneficiaryData, ruleData, depositData, transferData);
    }

    public record UserDataExport(Instant exportedAt, ProfileExport profile, KycExport kyc,
            SalaryExport salarySchedule, SalaryAccountExport salaryCollectionAccount, NotificationPreferencesExport notificationPreferences, List<WalletExport> wallets, List<BeneficiaryExport> beneficiaries,
            List<RuleExport> splitRules, List<DepositExport> deposits, List<TransferExport> transfers) {}
    public record ProfileExport(UUID id, String accountId, String fullName, String email, String phone,
            String countryCode, String currency, String employerName, boolean emailVerified, Instant createdAt) {}
    public record KycExport(String referenceId, String status, Instant createdAt, Instant completedAt,
            Instant reviewedAt, UUID reviewedBy, String reviewReason, String providerStatus, String idType, Boolean providerOverallStatus,
            Boolean amlStatus, Boolean identityChecksPassed, Boolean livenessPassed) {}
    public record SalaryExport(String frequency, java.time.LocalDate nextPayDate,
            Long expectedAmountMinor, boolean active, String notes, Instant createdAt, Instant updatedAt) {}
    public record SalaryAccountExport(String bankName, String accountNumber, String accountType, String status, String providerReference) {}
    public record NotificationPreferencesExport(boolean inAppEnabled, boolean emailEnabled, boolean smsEnabled) {}
    public record WalletExport(UUID id, String name, String type, String currency, long balanceMinor,
            Instant createdAt, Instant updatedAt) {}
    public record BeneficiaryExport(UUID id, String bankCode, String bankName, String accountName,
            String accountNumber, Instant createdAt) {}
    public record RuleExport(UUID id, String name, String type, long value, String currency,
            int priority, boolean enabled, String destinationType, String destinationReference,
            Instant createdAt) {}
    public record DepositExport(UUID id, long amountMinor, String currency, String source,
            String externalReference, String status, Instant receivedAt) {}
    public record TransferExport(UUID id, UUID beneficiaryId, UUID walletAccountId, long amountMinor,
            String currency, String reference, String status, String narration,
            String providerTransferId, Instant createdAt, Instant updatedAt) {}
}
