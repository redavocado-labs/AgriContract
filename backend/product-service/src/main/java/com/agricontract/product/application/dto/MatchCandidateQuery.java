package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.CoffeeType;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Contract MatchCandidateQuery.
 *
 * @param listingIds re-check only these listings; null scans all
 */
public record MatchCandidateQuery(
        @NotNull CoffeeType coffeeType,
        @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal quantityKg,
        @NotNull Boolean requireEudrPass,
        @Size(max = 200) List<@NotNull UUID> listingIds,
        @Min(0) Integer page,
        @Min(1) @Max(500) Integer size
) {
    private static final int DEFAULT_SIZE = 200;

    public MatchCandidateQuery {
        page = page == null ? 0 : page;
        size = size == null ? DEFAULT_SIZE : size;
    }

    // additionalProperties: false in the contract
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property in match candidate query: " + name);
    }
}
