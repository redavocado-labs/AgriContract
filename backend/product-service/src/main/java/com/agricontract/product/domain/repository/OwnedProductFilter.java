package com.agricontract.product.domain.repository;

/**
 * listMyProducts (#747), with the owner rule of Product.isOwnedBy: the products of the organization, and those the
 * account created while it was in none.
 *
 * @param organizationId null when the caller is in no organization
 * @param nameContains   null = any name
 */
public record OwnedProductFilter(String organizationId, String userId, String nameContains) {
}
