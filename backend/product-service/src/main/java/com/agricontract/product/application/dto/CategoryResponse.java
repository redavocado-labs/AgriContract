package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.model.vo.Commodity;
import lombok.Builder;

@Builder
public record CategoryResponse(
        String categoryId,
        String name,
        CategoryStatus status,
        String rejectionReason,
        String proposedBy,
        String proposedByOrgName, // the proposer's organization when proposed; null when unknown (#836)
        Commodity commodity
) {}
