package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ProductResponse;
import com.agricontract.product.domain.model.Product;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.repository.CategoryRepository;
import com.agricontract.product.domain.repository.ListingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** ProductResponse with the values that are not on the product itself (#747). */
@Component
@RequiredArgsConstructor
class ProductViews {

    private final CategoryRepository categoryRepository;
    private final ListingRepository listingRepository;

    ProductResponse of(Product product) {
        return ProductResponse.from(product, namesOf(List.of(product)).get(product.getCategoryId()));
    }

    /** With archived and openListingCount; one read each for the whole page. */
    List<ProductResponse> forOwner(List<Product> products) {
        Map<String, String> names = namesOf(products);
        Map<ProductId, Long> open = listingRepository.countOpenByProduct(
                products.stream().map(Product::getProductId).toList());
        return products.stream().map(product -> ProductResponse.forOwner(product, names.get(product.getCategoryId()),
                open.getOrDefault(product.getProductId(), 0L))).toList();
    }

    // copied to a HashMap: a product from before categories has a null categoryId, and Map.of().get(null) throws
    private Map<String, String> namesOf(List<Product> products) {
        return new HashMap<>(categoryRepository.findNames(
                products.stream().map(Product::getCategoryId).filter(Objects::nonNull).distinct().toList()));
    }
}
