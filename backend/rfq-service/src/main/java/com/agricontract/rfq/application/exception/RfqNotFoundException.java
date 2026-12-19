package com.agricontract.rfq.application.exception;

public class RfqNotFoundException extends RuntimeException {
    public RfqNotFoundException() {
        super("RFQ not found");
    }
}
