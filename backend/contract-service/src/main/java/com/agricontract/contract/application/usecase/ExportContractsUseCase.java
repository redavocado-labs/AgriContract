package com.agricontract.contract.application.usecase;

import com.agricontract.contract.domain.repository.ContractFilter;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.ContractSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** exportMyContracts (#856): every contract the list would show for the same filter, newest first, on one page. */
@Service
@RequiredArgsConstructor
public class ExportContractsUseCase {

    private final ContractRepository contractRepository;

    public List<ContractSummary> execute(ContractFilter filter) {
        return contractRepository.findSummaries(filter);
    }
}
