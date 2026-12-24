package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.Category;
import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.model.vo.Commodity;
import com.agricontract.product.domain.repository.CategoryListing;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/**
 * CategoryDetail (supplementary-services-api.yaml, #901). proposedByOrgName: the proposer's organization when the
 * category was proposed, null when unknown (#836).
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record CategoryDetail(String categoryId, String name, CategoryStatus status, String rejectionReason,
                             String proposedBy, String proposedByOrgName, Commodity commodity,
                             Instant createdAt, long productCount) {

    public static CategoryDetail from(CategoryListing listing) {
        Category c = listing.category();
        return new CategoryDetail(c.getCategoryId().value(), c.getName(), c.getStatus(), c.getRejectionReason(),
                c.getProposedBy(), c.getProposedByOrgName(), c.getCommodity(), listing.createdAt(),
                listing.productCount());
    }
}
