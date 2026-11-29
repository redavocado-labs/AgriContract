package com.agricontract.contract.application.usecase;

import com.agricontract.contract.domain.repository.FundingCureRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * listMilestoneFundingFailures (#239): the OPERATOR queue for retryMilestoneFunding across all contracts (the role is
 * checked at the endpoint). page >= 0, size 1..100.
 */
@Service
@RequiredArgsConstructor
public class ListMilestoneFundingFailuresUseCase {
    public static final int MAX_SIZE = 100;

    private final FundingCureRepository cures;

    public record PageView(List<FundingCureRepository.Failure> content, int page, int size, long totalElements,
                           int totalPages) {}

    public PageView execute(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("page must be >= 0 and size between 1 and " + MAX_SIZE);
        }
        FundingCureRepository.FailurePage result = cures.findFailures(page, size);
        int totalPages = (int) ((result.totalElements() + size - 1) / size);
        return new PageView(result.content(), page, size, result.totalElements(), totalPages);
    }
}
