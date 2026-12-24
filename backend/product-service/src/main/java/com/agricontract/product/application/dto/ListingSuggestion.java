package com.agricontract.product.application.dto;

/** suggestListings item (#901). SELLER: the organization name of a listing's seller (#836). */
public record ListingSuggestion(String text, Kind kind) {

    public enum Kind {
        PRODUCT,
        REGION,
        SELLER
    }
}
