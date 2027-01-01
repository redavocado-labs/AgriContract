package com.agricontract.contract.application.service;

import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.repository.ContractRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Set;

/**
 * Who may read the lists of one contract (#1052): its buyer and seller, and the staff roles the operation names. An
 * unknown contract is 404 for everyone, somebody else's contract 403. The role itself is checked by ContractAction;
 * no fallback between staff roles.
 */
@Service
@RequiredArgsConstructor
public class ContractReadAccess {
    private final ContractRepository contracts;

    public Contract require(String contractId, String actorId, Set<String> actorRoles, Set<String> staffRoles) {
        Contract contract = contracts.findById(new ContractId(contractId))
                .orElseThrow(() -> new ContractNotFoundException(contractId));
        if (actorRoles.stream().noneMatch(staffRoles::contains) && contract.roleOf(actorId).isEmpty()) {
            throw new UnauthorizedContractAccessException("This user is not a party of this contract.");
        }
        return contract;
    }
}
