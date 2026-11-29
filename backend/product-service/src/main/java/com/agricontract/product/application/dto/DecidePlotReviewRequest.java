package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotReviewDecisionType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** decidePlotReview body: the decision and the Operator's note, both required. */
public record DecidePlotReviewRequest(
        @NotNull PlotReviewDecisionType decision,
        @NotBlank @Size(max = PlotReview.MAX_NOTE_LENGTH) String note
) {
}
