package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.Category;

import java.time.Instant;

/** A category as the category lists show it (#901): with when it was proposed and how many products use it. */
public record CategoryListing(Category category, Instant createdAt, long productCount) {
}
