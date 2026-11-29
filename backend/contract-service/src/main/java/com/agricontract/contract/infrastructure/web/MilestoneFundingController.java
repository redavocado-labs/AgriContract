package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.exception.UnauthorizedContractActionException;
import com.agricontract.contract.application.usecase.ListMilestoneFundingFailuresUseCase;
import com.agricontract.contract.application.usecase.RetryMilestoneFundingUseCase;
import com.agricontract.contract.domain.repository.FundingCureRepository;
import com.agricontract.contract.infrastructure.web.dto.MilestoneDetailResponse.FundingCureView;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class MilestoneFundingController {
    private final RetryMilestoneFundingUseCase retry;
    private final ListMilestoneFundingFailuresUseCase failures;

    @PostMapping("/api/v1/contracts/{contractId}/milestones/{milestoneId}/funding/retry")
    @Operation(summary = "Operator: retry the failed milestone funding lock")
    public ResponseEntity<Void> retry(@PathVariable UUID contractId, @PathVariable UUID milestoneId,
                                      @RequestHeader("Idempotency-Key") UUID key, Authentication actor) {
        requireOperator(actor, "Only OPERATOR can retry milestone funding.");
        retry.execute(contractId.toString(), milestoneId.toString(), actor.getName(), key);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/v1/contracts/milestone-funding-failures")
    @Operation(operationId = "listMilestoneFundingFailures", summary = "OPERATOR: the failed milestone funding queue")
    public ResponseEntity<Page> list(@RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "20") int size, Authentication actor) {
        requireOperator(actor, "Only OPERATOR can read the failed milestone funding queue.");
        var view = failures.execute(page, size);
        return ResponseEntity.ok(new Page(view.content().stream().map(Item::from).toList(), view.page(),
                view.size(), view.totalElements(), view.totalPages()));
    }

    private static void requireOperator(Authentication actor, String message) {
        if (actor.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_OPERATOR"))) {
            throw new UnauthorizedContractActionException(message);
        }
    }

    /** MilestoneFundingFailurePage (golden-flow-api.yaml, #239). */
    public record Page(List<Item> content, int page, int size, long totalElements, int totalPages) {}

    /** MilestoneFundingFailure: fundingCure is null for a bank or system failure only. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Item(String contractId, String milestoneId, int milestoneIndex, String buyerOrgName,
                       String sellerOrgName, String batchAmount, String fundingFailureReason,
                       FundingCureView fundingCure) {
        static Item from(FundingCureRepository.Failure f) {
            return new Item(f.contractId(), f.milestoneId(), f.milestoneIndex(), f.buyerOrgName(),
                    f.sellerOrgName(), f.batchAmount().wire(), f.failureReason(), FundingCureView.from(f.cure()));
        }
    }
}
