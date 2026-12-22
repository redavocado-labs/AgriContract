package com.agricontract.gateway.infrastructure.security;

import com.agricontract.gateway.infrastructure.web.GatewayErrorResponses;
import org.springframework.http.HttpStatus;

/**
 * A token the security chain accepted but that carries no usable identity: no subject (401) or no application role
 * (403). Whoever reads the identity answers it with the ErrorEnvelope (#993).
 */
public final class RejectedTokenException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    private RejectedTokenException(HttpStatus status, String code, String message) {
        super(message, null, false, false);
        this.status = status;
        this.code = code;
    }

    static RejectedTokenException missingSubject() {
        return new RejectedTokenException(HttpStatus.UNAUTHORIZED, GatewayErrorResponses.UNAUTHORIZED,
                "Invalid token: Missing subject");
    }

    static RejectedTokenException noApplicationRole() {
        return new RejectedTokenException(HttpStatus.FORBIDDEN, GatewayErrorResponses.FORBIDDEN,
                "Invalid token: No application role");
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
