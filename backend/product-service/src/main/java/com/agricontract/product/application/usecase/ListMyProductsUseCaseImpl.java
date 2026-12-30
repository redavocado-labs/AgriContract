package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ProductPage;
import com.agricontract.product.application.port.SellerOrganizationPort;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.model.vo.SellerOrganization;
import com.agricontract.product.domain.repository.OwnedProductFilter;
import com.agricontract.product.domain.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * listMyProducts (#747): the products of the caller's organization, archived ones included, newest first. A read, so
 * a member without TRADE sees them too. user-service down is 503, never a list that is silently incomplete.
 */
@Service
@RequiredArgsConstructor
public class ListMyProductsUseCaseImpl implements ListMyProductsUseCase {

    private final ProductRepository productRepository;
    private final SellerOrganizationPort organizationPort;
    private final ProductViews views;

    @Override
    public ProductPage execute(String sellerId, String nameContains, PageQuery page) {
        String organizationId = organizationPort.organizationOf(sellerId)
                .map(SellerOrganization::organizationId).orElse(null);
        OwnedProductFilter filter = new OwnedProductFilter(organizationId, sellerId, nameContains);
        return ProductPage.of(views.forOwner(productRepository.findOwned(filter, page)),
                productRepository.countOwned(filter), page);
    }
}
