package com.agricontract.contract.application.dto;

import com.agricontract.contract.domain.model.vo.ContractStatus;

import java.util.Map;

/** One page of listContracts; statusCounts covers every contract on the caller's side, whatever the other filters. */
public record ContractPageView(PagedResult<ContractDetail> page, Map<ContractStatus, Long> statusCounts) {
}
