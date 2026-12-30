package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.Product;
import com.agricontract.product.domain.model.vo.ProductId;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductRepository {
    Product save(Product product);

    Optional<Product> findById(ProductId productId);

    /** The product with its row locked until the transaction ends. */
    Optional<Product> lockForEdit(ProductId productId);

    /** The products with these ids that exist, in no particular order (one read for a page of listings, #901). */
    List<Product> findAllById(Collection<ProductId> productIds);

    /** listMyProducts (#747): the products this caller owns, archived ones included, newest first. */
    List<Product> findOwned(OwnedProductFilter filter, PageQuery page);

    long countOwned(OwnedProductFilter filter);
}
