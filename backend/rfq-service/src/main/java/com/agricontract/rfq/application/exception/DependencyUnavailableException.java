package com.agricontract.rfq.application.exception;

/** A service rfq-service depends on did not answer usably. The message names the dependency and a category only. */
public class DependencyUnavailableException extends RuntimeException {
    public DependencyUnavailableException(String dependency, String category) {
        super(dependency + " unavailable: " + category, null, false, false);
    }
}
