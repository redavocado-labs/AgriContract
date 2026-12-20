package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.repository.PageQuery;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** listPlotReviews query: status filter (default the open ones) and paging; the order is fixed, oldest first. */
@Data
public class PlotReviewPageRequest {

    private List<PlotReviewStatus> status;

    // only reviews with this reason (#901)
    private PlotReviewReason reason;

    // household label or seller id contains (case-insensitive; answer Q8 on #901)
    @Size(min = 1, max = 100)
    private String q;

    @Min(0) @Max(10000)
    private Integer page = 0;

    @Min(1) @Max(100)
    private Integer size = 20;

    public Set<PlotReviewStatus> statuses() {
        return status == null || status.isEmpty()
                ? EnumSet.of(PlotReviewStatus.OPEN, PlotReviewStatus.NEEDS_EVIDENCE)
                : EnumSet.copyOf(status);
    }

    public PageQuery toPageQuery() {
        return PageQuery.of(page != null ? page : 0, size != null ? size : 20);
    }
}
