package com.agricontract.product.application.dto;

import java.util.List;

/** listPlotReviews response, exactly the contract's PlotReviewPage. */
public record PlotReviewPage(List<PlotReviewItem> content, int page, int size, long totalElements,
                             int totalPages) {
}
