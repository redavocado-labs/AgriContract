package com.agricontract.rfq.application.dto;

/** One checkConsentInternal item: code RFQ_AUTO_INTRODUCTION / LISTING_AUTO_INTRODUCTION, scope RFQ / LISTING. */
public record ConsentCheck(String code, String scopeType, String scopeId) {

    public static ConsentCheck buyer(java.util.UUID rfqId) {
        return new ConsentCheck("RFQ_AUTO_INTRODUCTION", "RFQ", rfqId.toString());
    }

    public static ConsentCheck seller(java.util.UUID listingId) {
        return new ConsentCheck("LISTING_AUTO_INTRODUCTION", "LISTING", listingId.toString());
    }
}
