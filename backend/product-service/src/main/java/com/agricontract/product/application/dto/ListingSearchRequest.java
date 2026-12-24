package com.agricontract.product.application.dto;

import com.agricontract.product.common.PaginatedRequest;
import com.agricontract.product.domain.model.vo.CoffeeType;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.repository.ListingSearchFilter;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/** searchListings query (#901). An unknown province or coffeeType is 400. */
@Data
@EqualsAndHashCode(callSuper = true)
public class ListingSearchRequest extends PaginatedRequest {

    private static final String PRICE = "^[0-9]+\\.[0-9]{2}$";

    /** Keep a listing only when its seller's public reputation score is at least this; unrated sellers pass. */
    @Min(0) @Max(100)
    private Integer minSellerScore;

    @Size(min = 1, max = 100)
    private String q;

    private Province province;

    private CoffeeType coffeeType;

    @Pattern(regexp = PRICE)
    private String minPrice;

    @Pattern(regexp = PRICE)
    private String maxPrice;

    @DecimalMin("0")
    private BigDecimal minQuantityKg;

    // ISO date; parsed in toFilter, a date that does not exist is 400
    @Pattern(regexp = "^[0-9]{4}-[0-9]{2}-[0-9]{2}$")
    private String availableBy;

    private Boolean verifiedPlotsOnly;

    @Size(min = 1, max = 255)
    private String sellerId;

    /** D132: only the listings of this seller organization. */
    @Pattern(regexp = "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    private String sellerOrganizationId;

    private ListingSearchFilter.Sort sort;

    public ListingSearchFilter toFilter() {
        return new ListingSearchFilter(q, province, coffeeType,
                minPrice == null ? null : new BigDecimal(minPrice), maxPrice == null ? null : new BigDecimal(maxPrice),
                minQuantityKg, availableBy == null ? null : date(availableBy), Boolean.TRUE.equals(verifiedPlotsOnly),
                sellerId, sellerOrganizationId == null ? null : sellerOrganizationId.toLowerCase(Locale.ROOT), sort);
    }

    private static LocalDate date(String iso) {
        try {
            return LocalDate.parse(iso);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("availableBy is not a date: " + iso);
        }
    }
}
