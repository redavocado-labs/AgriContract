package com.agricontract.escrow.application.exception;

public class ContractEscrowNotFoundException extends RuntimeException {
    public ContractEscrowNotFoundException(String contractId) {
        super("No escrow for contract " + contractId);
    }
}
