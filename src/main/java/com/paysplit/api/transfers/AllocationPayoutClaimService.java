package com.paysplit.api.transfers;

import com.paysplit.api.deposits.AllocationEntryRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AllocationPayoutClaimService {
    private final AllocationEntryRepository entries;

    public AllocationPayoutClaimService(AllocationEntryRepository entries) {
        this.entries = entries;
    }

    @Transactional
    public boolean claim(UUID entryId) {
        return entries.claimPendingTransfer(entryId) == 1;
    }
}
