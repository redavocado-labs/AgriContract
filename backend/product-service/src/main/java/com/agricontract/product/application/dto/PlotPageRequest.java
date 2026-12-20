package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.repository.PlotFilter;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/** listMyPlots paging and filters. The order is fixed (newest import first), so unlike PaginatedRequest there is no sort. */
@Data
public class PlotPageRequest {

    @Min(0) @Max(10000)
    private Integer page = 0;

    @Min(1) @Max(100)
    private Integer size = 20;

    // listMyPlots filters (#901): household label contains q; the geo check status and risk level
    @Size(min = 1, max = 100)
    private String q;

    private GeoVerificationStatus geoVerificationStatus;

    private GeoRiskLevel geoRiskLevel;

    // the latest review of the plot's current shape (answer Q7 on #901)
    private PlotReviewStatus reviewStatus;

    public PlotFilter toFilter() {
        return new PlotFilter(q, geoVerificationStatus, geoRiskLevel, reviewStatus);
    }

    public PageQuery toPageQuery() {
        return PageQuery.of(page != null ? page : 0, size != null ? size : 20);
    }
}
