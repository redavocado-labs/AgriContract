package com.agricontract.product.application.usecase;

import com.agricontract.product.common.exception.ListingNotFoundException;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.model.vo.SellerOrganization;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.testsupport.GoodsFixtures;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GetListingOwnerUseCaseImplTest {

    private final ListingRepository listings = mock(ListingRepository.class);
    private final GetListingOwnerUseCase useCase = new GetListingOwnerUseCaseImpl(listings);

    @Test
    void anyStatus_answersTheOrganization_andALegacyListingWithoutOne404() {
        Listing owned = listing("listing-1");
        owned.belongsTo(new SellerOrganization("6f1c2a5e-0000-4000-8000-000000000001", "HTX"));
        when(listings.findById(new ListingId("listing-1"))).thenReturn(Optional.of(owned));
        when(listings.findById(new ListingId("listing-2"))).thenReturn(Optional.of(listing("listing-2")));
        when(listings.findById(new ListingId("listing-3"))).thenReturn(Optional.empty());

        assertThat(useCase.execute("listing-1").sellerOrganizationId())
                .isEqualTo("6f1c2a5e-0000-4000-8000-000000000001");
        assertThatThrownBy(() -> useCase.execute("listing-2")).isInstanceOf(ListingNotFoundException.class);
        assertThatThrownBy(() -> useCase.execute("listing-3")).isInstanceOf(ListingNotFoundException.class);
    }

    @Test
    void theOrganizationOfAListingNeverChanges() {
        Listing owned = listing("listing-1");
        owned.belongsTo(new SellerOrganization("6f1c2a5e-0000-4000-8000-000000000001", "HTX"));

        assertThatThrownBy(() -> owned.belongsTo(new SellerOrganization("6f1c2a5e-0000-4000-8000-000000000002",
                "Khac"))).isInstanceOf(IllegalStateException.class);
    }

    private static Listing listing(String id) {
        return Listing.create(new ListingId(id), "seller-1", new ProductId("product-1"), "Ca phe Robusta",
                "https://cdn.test/cover.jpg", new BigDecimal("100"), new BigDecimal("10"), new BigDecimal("50000.00"),
                PlotFixtures.onePlot(), GoodsFixtures.coffeeGoods());
    }
}
