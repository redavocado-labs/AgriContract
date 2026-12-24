package com.agricontract.contract.application.usecase;

import com.agricontract.contract.domain.model.milestone.FundingCure;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.domain.repository.FundingCureRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * listMilestoneFundingFailures (#239): the OPERATOR queue for retryMilestoneFunding across all contracts (the role is
 * checked by ContractAction). page >= 0, size 1..100.
 */
@Service
@RequiredArgsConstructor
public class ListMilestoneFundingFailuresUseCase {
    public static final int MAX_SIZE = 100;

    private final FundingCureRepository cures;

    /** One FUNDING_FAILED milestone; cure is null for a bank or system failure only. */
    public record FailureView(String contractId, String milestoneId, int milestoneIndex, String buyerOrgName,
                              String sellerOrgName, VndAmount batchAmount, String failureReason, FundingCure cure) {
        static FailureView from(FundingCureRepository.Failure f) {
            return new FailureView(f.contractId(), f.milestoneId(), f.milestoneIndex(), f.buyerOrgName(),
                    f.sellerOrgName(), f.batchAmount(), f.failureReason(), f.cure());
        }
    }

    public record PageView(List<FailureView> content, int page, int size, long totalElements,
                           int totalPages) {}

    public PageView execute(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("page must be >= 0 and size between 1 and " + MAX_SIZE);
        }
        FundingCureRepository.FailurePage result = cures.findFailures(page, size);
        int totalPages = (int) ((result.totalElements() + size - 1) / size);
        return new PageView(result.content().stream().map(FailureView::from).toList(), page, size,
                result.totalElements(), totalPages);
    }
}
