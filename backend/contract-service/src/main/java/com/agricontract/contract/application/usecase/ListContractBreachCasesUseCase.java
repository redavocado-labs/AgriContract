package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.BreachCaseCommands;
import com.agricontract.contract.application.dto.BreachCaseView;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.ContractReadAccess;
import com.agricontract.contract.domain.repository.BreachCaseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Set;

/**
 * listContractBreachCases (#1052): every case of one contract, newest first, force majeure claims included (they have
 * no other list per contract). page >= 0, size 1..100.
 */
@Service
@RequiredArgsConstructor
public class ListContractBreachCasesUseCase {
    public static final int MAX_SIZE = 100;
    static final Set<String> STAFF = Set.of("OPERATOR", "ARBITRATOR");

    private final ContractReadAccess access;
    private final BreachCaseRepository breachCases;
    private final TransactionRunner transactions;

    public BreachCaseCommands.BreachCasePageView execute(String contractId, int page, int size, String actorId,
                                                         Set<String> roles) {
        return transactions.inTransaction(() -> {
            access.require(contractId, actorId, roles, STAFF);
            if (page < 0 || size < 1 || size > MAX_SIZE) {
                throw new IllegalArgumentException("page must be >= 0 and size between 1 and " + MAX_SIZE);
            }
            BreachCaseRepository.Page result = breachCases.findPageByContractId(contractId, page, size);
            return new BreachCaseCommands.BreachCasePageView(
                    result.content().stream().map(BreachCaseView::from).toList(), page, size, result.totalElements(),
                    (int) ((result.totalElements() + size - 1) / size));
        });
    }
}
