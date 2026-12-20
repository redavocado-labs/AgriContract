package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.ModerateListingRequest;
import com.agricontract.product.application.dto.StaffListingQueryRequest;
import com.agricontract.product.application.dto.StaffListingPage;
import com.agricontract.product.application.usecase.ModerateListingUseCase;
import com.agricontract.product.application.usecase.SearchListingsForStaffUseCase;
import com.agricontract.product.domain.model.vo.ListingModerationAction;
import com.agricontract.product.domain.repository.PageQuery;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Listing moderation (D158) under the canonical admin prefix, OPERATOR only, no ADMIN fallback (data-governance §5.4).
@RestController
@RequestMapping("/api/v1/admin/listings")
@RequiredArgsConstructor
@PreAuthorize("hasRole('OPERATOR')")
public class AdminListingController {

    private final SearchListingsForStaffUseCase searchListingsForStaffUseCase;
    private final ModerateListingUseCase moderateListingUseCase;

    @GetMapping
    public ResponseEntity<StaffListingPage> searchListingsForStaff(
            @ModelAttribute @Valid StaffListingQueryRequest request) {
        PageQuery page = request.toPageQuery();
        return ResponseEntity.ok(StaffListingPage.of(
                searchListingsForStaffUseCase.execute(request.toFilter(), page), page));
    }

    @PostMapping("/{listingId}/suspend")
    public ResponseEntity<Void> suspendListing(@PathVariable String listingId,
                                               @RequestHeader("Idempotency-Key") String idempotencyKey,
                                               @RequestHeader("X-User-Id") String operatorId,
                                               @RequestBody @Valid ModerateListingRequest request) {
        moderateListingUseCase.execute(operatorId, listingId, idempotencyKey, ListingModerationAction.SUSPEND,
                request.reason());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{listingId}/unsuspend")
    public ResponseEntity<Void> unsuspendListing(@PathVariable String listingId,
                                                 @RequestHeader("Idempotency-Key") String idempotencyKey,
                                                 @RequestHeader("X-User-Id") String operatorId,
                                                 @RequestBody @Valid ModerateListingRequest request) {
        moderateListingUseCase.execute(operatorId, listingId, idempotencyKey, ListingModerationAction.UNSUSPEND,
                request.reason());
        return ResponseEntity.noContent().build();
    }
}
