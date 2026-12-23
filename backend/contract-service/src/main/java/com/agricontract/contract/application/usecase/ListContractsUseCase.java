package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.ContractResponse;
import com.agricontract.contract.application.dto.PagedResult;
import com.agricontract.contract.domain.repository.ContractFilter;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.PageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ListContractsUseCase {

    private final ContractRepository contractRepository;

    public PagedResult<ContractResponse> execute(ContractFilter filter, PageQuery page) {
        List<ContractResponse> content = contractRepository.find(filter, page).stream()
                .map(ContractResponse::from).toList();
        long total = contractRepository.count(filter);
        int totalPages = (int) Math.ceil((double) total / page.size());
        return new PagedResult<>(
                content,
                page.page(),
                page.size(),
                total,
                totalPages,
                page.page() == 0,
                totalPages == 0 || page.page() >= totalPages - 1,
                content.isEmpty()
        );
    }
}
