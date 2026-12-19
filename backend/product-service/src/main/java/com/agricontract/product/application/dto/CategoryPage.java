package com.agricontract.product.application.dto;

import java.util.List;

/** CategoryPage (listCategoriesForReview, #901). */
public record CategoryPage(List<CategoryDetail> content, int page, int size, long totalElements, int totalPages) {
}
