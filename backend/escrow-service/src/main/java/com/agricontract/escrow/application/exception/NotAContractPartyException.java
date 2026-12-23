package com.agricontract.escrow.application.exception;

public class NotAContractPartyException extends RuntimeException {
    public NotAContractPartyException() {
        super("Only a party of the contract sees its escrow");
    }
}
