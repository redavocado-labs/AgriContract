package com.agricontract.bank.application.usecase;

import com.agricontract.bank.domain.model.NegativeLedgerPool;
import com.agricontract.bank.domain.repository.LedgerEntryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class FindNegativeLedgerPoolsUseCase {

    private final LedgerEntryRepository ledger;

    public List<NegativeLedgerPool> execute() {
        return ledger.findNegativePools();
    }
}
