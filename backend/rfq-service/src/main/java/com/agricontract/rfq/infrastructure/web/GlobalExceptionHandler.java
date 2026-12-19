package com.agricontract.rfq.infrastructure.web;

import com.agricontract.rfq.application.exception.DependencyUnavailableException;
import com.agricontract.rfq.application.exception.IdempotencyKeyReusedException;
import com.agricontract.rfq.application.exception.RfqAccessDeniedException;
import com.agricontract.rfq.application.exception.RfqNotFoundException;
import com.agricontract.rfq.domain.model.RfqRuleViolation;
import com.agricontract.web.error.ErrorEnvelope;
import com.agricontract.web.error.ErrorEnvelopeExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

@RestControllerAdvice
public class GlobalExceptionHandler extends ErrorEnvelopeExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(RfqRuleViolation.class)
    public ResponseEntity<ErrorEnvelope> rule(RfqRuleViolation ex, HttpServletRequest request) {
        HttpStatus status = ex.kind() == RfqRuleViolation.Kind.CONFLICT ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
        return envelope(status, ex.code(), ex.getMessage(), request);
    }

    @ExceptionHandler(RfqAccessDeniedException.class)
    public ResponseEntity<ErrorEnvelope> denied(RfqAccessDeniedException ex, HttpServletRequest request) {
        return envelope(HttpStatus.FORBIDDEN, ex.code(), ex.getMessage(), request);
    }

    @ExceptionHandler(RfqNotFoundException.class)
    public ResponseEntity<ErrorEnvelope> notFound(RfqNotFoundException ex, HttpServletRequest request) {
        return envelope(HttpStatus.NOT_FOUND, "RFQ_NOT_FOUND", ex.getMessage(), request);
    }

    @ExceptionHandler(IdempotencyKeyReusedException.class)
    public ResponseEntity<ErrorEnvelope> reused(IdempotencyKeyReusedException ex, HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED", ex.getMessage(), request);
    }

    @ExceptionHandler(DependencyUnavailableException.class)
    public ResponseEntity<ErrorEnvelope> unavailable(DependencyUnavailableException ex, HttpServletRequest request) {
        LOG.warn("event=rfq_dependency_unavailable detail={}", ex.getMessage());
        return envelope(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", "A dependency is unavailable",
                request);
    }

    @ExceptionHandler({ConstraintViolationException.class, HandlerMethodValidationException.class})
    public ResponseEntity<ErrorEnvelope> constraint(Exception ex, HttpServletRequest request) {
        return envelope(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Invalid paging parameter", request);
    }
}
