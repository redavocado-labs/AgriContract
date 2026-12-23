package com.agricontract.escrow.application.usecase;

import com.agricontract.escrow.application.exception.ContractEscrowNotFoundException;
import com.agricontract.escrow.application.exception.NotAContractPartyException;
import com.agricontract.escrow.domain.model.EscrowContract;
import com.agricontract.escrow.domain.model.EscrowPosition;
import com.agricontract.escrow.domain.repository.EscrowContractRepository;
import com.agricontract.escrow.domain.repository.EscrowPositionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** getContractEscrow (#899). */
@Service
@RequiredArgsConstructor
public class GetContractEscrowUseCase {

    private final EscrowContractRepository contracts;
    private final EscrowPositionRepository positions;

    public List<EscrowPosition> forOperator(String contractId) {
        contract(contractId);
        return positions.findByContract(contractId);
    }

    public List<EscrowPosition> forParty(String contractId, String userId) {
        EscrowContract contract = contract(contractId);
        if (!userId.equals(contract.buyerId()) && !userId.equals(contract.sellerId())) {
            throw new NotAContractPartyException();
        }
        return positions.findByContract(contractId);
    }

    private EscrowContract contract(String contractId) {
        return contracts.find(contractId).orElseThrow(() -> new ContractEscrowNotFoundException(contractId));
    }
}
