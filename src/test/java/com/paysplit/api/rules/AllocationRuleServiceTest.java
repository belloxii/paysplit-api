package com.paysplit.api.rules;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.api.allocation.AllocationCalculator;
import com.paysplit.api.allocation.AllocationRuleType;
import com.paysplit.api.audit.AuditEventService;
import com.paysplit.api.beneficiaries.BeneficiaryEntity;
import com.paysplit.api.beneficiaries.BeneficiaryRepository;
import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.wallet.SavingsWalletMetadataRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class AllocationRuleServiceTest {
    @Test
    void preventsMoreThanOneRuleForTheSameBeneficiary() {
        var rules = mock(AllocationRuleRepository.class);
        var beneficiaries = mock(BeneficiaryRepository.class);
        var users = mock(AppUserRepository.class);
        var user = mock(AppUser.class);
        var beneficiary = mock(BeneficiaryEntity.class);
        var userId = UUID.randomUUID();
        var beneficiaryId = UUID.randomUUID();
        when(users.findByEmailIgnoreCaseForUpdate("user@example.test")).thenReturn(Optional.of(user));
        when(user.getId()).thenReturn(userId);
        when(beneficiaries.findByIdAndUserIdAndArchivedFalse(beneficiaryId, userId)).thenReturn(Optional.of(beneficiary));
        when(rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(userId)).thenReturn(List.of(
                new AllocationRuleEntity(userId, "Existing family transfer", AllocationRuleType.FIXED,
                        10000, 4, true, "BENEFICIARY", beneficiaryId.toString())));
        var service = new AllocationRuleService(rules, beneficiaries,
                mock(SavingsWalletMetadataRepository.class), users,
                mock(AllocationCalculator.class), mock(AuditEventService.class));

        assertThrows(ResponseStatusException.class, () -> service.create("user@example.test",
                new AllocationRuleRequest("Second family transfer", AllocationRuleType.FIXED,
                        5000, 5, true, "BENEFICIARY", beneficiaryId.toString())));
        verify(rules, never()).save(any());
    }

    @Test
    void rejectsPriorityOutsideThePrdRange() {
        var users = mock(AppUserRepository.class);
        var user = mock(AppUser.class);
        var userId = UUID.randomUUID();
        when(users.findByEmailIgnoreCaseForUpdate("user@example.test")).thenReturn(Optional.of(user));
        when(user.getId()).thenReturn(userId);
        var rules = mock(AllocationRuleRepository.class);
        var service = new AllocationRuleService(rules, mock(BeneficiaryRepository.class),
                mock(SavingsWalletMetadataRepository.class), users,
                mock(AllocationCalculator.class), mock(AuditEventService.class));

        assertThrows(ResponseStatusException.class, () -> service.create("user@example.test",
                new AllocationRuleRequest("Invalid priority", AllocationRuleType.FIXED,
                        5000, 11, true, "LABEL", null)));
        verify(rules, never()).save(any());
    }

    @Test
    void newAllocationRuleCannotBeEnabledBeforeKycApproval() {
        var rules = mock(AllocationRuleRepository.class);
        var users = mock(AppUserRepository.class);
        var user = mock(AppUser.class);
        var kycSessions = mock(KycSessionRepository.class);
        var userId = UUID.randomUUID();
        when(users.findByEmailIgnoreCaseForUpdate("user@example.test")).thenReturn(Optional.of(user));
        when(user.getId()).thenReturn(userId);
        when(rules.findAllByUserIdOrderByPriorityAscCreatedAtAsc(userId)).thenReturn(List.of());
        when(rules.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(kycSessions.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.empty());

        var service = new AllocationRuleService(rules, mock(BeneficiaryRepository.class),
                mock(SavingsWalletMetadataRepository.class), users, mock(AllocationCalculator.class),
                mock(AuditEventService.class), kycSessions);

        var created = service.create("user@example.test",
                new AllocationRuleRequest("Emergency savings", AllocationRuleType.FIXED,
                        5_000, 1, true, "LABEL", null));

        assertFalse(created.enabled());
        verify(rules).save(any());
    }

}
