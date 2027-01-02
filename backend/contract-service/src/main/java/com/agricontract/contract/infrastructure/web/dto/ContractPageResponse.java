package com.agricontract.contract.infrastructure.web.dto;

import com.agricontract.contract.application.dto.ContractDetail;
import com.agricontract.contract.application.dto.ContractPageView;
import com.agricontract.contract.domain.model.vo.ContractStatus;

import java.util.List;
import java.util.Map;

/** ContractPage of golden-flow-api.yaml. */
public record ContractPageResponse(Map<ContractStatus, Long> statusCounts, List<Object> content, int page, int size,
                                   long totalElements, int totalPages) {

    public static ContractPageResponse from(ContractPageView view) {
        var page = view.page();
        return new ContractPageResponse(view.statusCounts(), page.content().stream().map(ContractPageResponse::body)
                .toList(), page.page(), page.size(), page.totalElements(), page.totalPages());
    }

    /** One contract: the frozen ContractResponse, or the old body of a Phase 1 row. */
    public static Object body(ContractDetail detail) {
        return detail.isCoffee() ? CoffeeContractResponse.from(detail.coffee()) : detail.legacy();
    }
}
