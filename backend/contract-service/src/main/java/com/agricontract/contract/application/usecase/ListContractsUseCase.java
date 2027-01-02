package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.ContractDetail;
import com.agricontract.contract.application.dto.ContractPageView;
import com.agricontract.contract.application.dto.ContractResponse;
import com.agricontract.contract.application.dto.PagedResult;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.ContractViews;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.repository.ContractFilter;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.PageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * listContracts: each row is what getContract answers, without listingAvailable, which would ask product-service once
 * per row (D189).
 */
@Service
@RequiredArgsConstructor
public class ListContractsUseCase {
    private final ContractRepository contractRepository;
    private final ContractViews views;
    private final TransactionRunner transactions;

    public ContractPageView execute(ContractFilter filter, PageQuery page) {
        return transactions.inTransaction(() -> {
            List<ContractDetail> content = contractRepository.find(filter, page).stream()
                    .map(c -> detail(c, filter.participantId())).toList();
            return new ContractPageView(PagedResult.of(content, page, contractRepository.count(filter)),
                    contractRepository.countByStatus(filter.participantId(), filter.role()));
        });
    }

    private ContractDetail detail(Contract contract, String viewerId) {
        return contract.getCoffeeTerms() == null ? new ContractDetail(null, ContractResponse.from(contract))
                : new ContractDetail(views.of(contract, viewerId), null);
    }
}
