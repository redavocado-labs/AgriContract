package com.agricontract.product.application.dto;

/** suggestListings item (#901). SELLER suggestions wait for organization names (#836). */
public record ListingSuggestion(String text, Kind kind) {

    public enum Kind {
        PRODUCT,
        REGION,
        SELLER
    }
}
