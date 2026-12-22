package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.ApproveOrganizationReviewCommand;
import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.dto.ProposeOrganizationReviewCommand;
import com.agricontract.user.application.usecase.ApproveOrganizationReviewUseCase;
import com.agricontract.user.application.usecase.GetOrganizationReviewUseCase;
import com.agricontract.user.application.usecase.ListOrganizationReviewsUseCase;
import com.agricontract.user.application.usecase.ProposeOrganizationReviewDecisionUseCase;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.OrganizationReviewStage;
import com.agricontract.user.infrastructure.web.dto.OrganizationReviewApprovalRequest;
import com.agricontract.user.infrastructure.web.dto.OrganizationReviewPageResponse;
import com.agricontract.user.infrastructure.web.dto.OrganizationReviewProposalRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// The OPERATOR's organization review queue, maker and checker steps (design §10.4, §10.6; SecurityConfig: OPERATOR
// only). The actor is the authenticated principal.
@RestController
@RequestMapping("/api/v1/admin/organizations/reviews")
@RequiredArgsConstructor
public class AdminOrganizationController {

    private final ListOrganizationReviewsUseCase listUseCase;
    private final GetOrganizationReviewUseCase getUseCase;
    private final ProposeOrganizationReviewDecisionUseCase proposeUseCase;
    private final ApproveOrganizationReviewUseCase approveUseCase;

    @GetMapping
    public OrganizationReviewPageResponse listOrganizationReviews(
            @RequestParam(required = false) OrganizationReviewKind kind,
            @RequestParam(required = false) OrganizationReviewStage stage,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (stage == OrganizationReviewStage.APPROVED || stage == OrganizationReviewStage.REJECTED) {
            // the contract's stage filter is the open stages only
            throw new IllegalArgumentException("stage must be WAITING_MAKER, WAITING_CHECKER, NEEDS_MORE_DOCUMENTS"
                    + " or ENHANCED_REVIEW");
        }
        return OrganizationReviewPageResponse.from(listUseCase.execute(kind, stage, page, size));
    }

    @GetMapping("/{reviewId}")
    public OrganizationReviewResponse getOrganizationReview(@PathVariable UUID reviewId,
                                                            Authentication authentication) {
        return getUseCase.execute(authentication.getName(), StaffRoles.of(authentication), reviewId.toString());
    }

    @PostMapping("/{reviewId}/proposal")
    public OrganizationReviewResponse proposeOrganizationReviewDecision(
            @PathVariable UUID reviewId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody @Valid OrganizationReviewProposalRequest request,
            @AuthenticationPrincipal String actorId) {
        return proposeUseCase.execute(new ProposeOrganizationReviewCommand(actorId, idempotencyKey,
                reviewId.toString(), request.toDomain()));
    }

    @PostMapping("/{reviewId}/approval")
    public OrganizationReviewResponse approveOrganizationReview(
            @PathVariable UUID reviewId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody @Valid OrganizationReviewApprovalRequest request,
            @AuthenticationPrincipal String actorId) {
        return approveUseCase.execute(new ApproveOrganizationReviewCommand(actorId, idempotencyKey,
                reviewId.toString(), request.approve(), request.note(), request.overrideReason()));
    }
}
