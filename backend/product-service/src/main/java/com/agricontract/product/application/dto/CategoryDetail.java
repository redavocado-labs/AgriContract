package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.Category;
import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.model.vo.Commodity;
import com.agricontract.product.domain.repository.CategoryListing;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/**
 * CategoryDetail (supplementary-services-api.yaml, #901). proposedByOrgName (planned) is left out until organizations
 * exist (#836).
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record CategoryDetail(String categoryId, String name, CategoryStatus status, String rejectionReason,
                             String proposedBy, Commodity commodity, Instant createdAt, long productCount) {

    public static CategoryDetail from(CategoryListing listing) {
        Category c = listing.category();
        return new CategoryDetail(c.getCategoryId().value(), c.getName(), c.getStatus(), c.getRejectionReason(),
                c.getProposedBy(), c.getCommodity(), listing.createdAt(), listing.productCount());
    }
}
