package com.agricontract.bank.infrastructure.web;

/** A demo-controls request that is not {"insufficient": true|false} for a UUID user: 400 VALIDATION_ERROR. */
public class InvalidDemoRequestException extends RuntimeException {
    public InvalidDemoRequestException(String message) {
        super(message);
    }
}
