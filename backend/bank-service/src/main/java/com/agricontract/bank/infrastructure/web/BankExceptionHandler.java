package com.agricontract.bank.infrastructure.web;

import com.agricontract.bank.application.exception.InvalidLedgerQueryException;
import com.agricontract.bank.application.exception.VerifierRequestException;
import com.agricontract.web.error.ApiException;
import com.agricontract.web.error.ErrorEnvelope;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.util.StringUtils;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.UUID;

/**
 * Local handler producing the shared ErrorEnvelope shape. ErrorEnvelopeExceptionHandler itself is not extended: it
 * references Spring Security, which bank-service does not have.
 */
@Slf4j
@RestControllerAdvice
public class BankExceptionHandler {

    @ExceptionHandler(InvalidLedgerQueryException.class)
    public ResponseEntity<ErrorEnvelope> handleInvalidQuery(InvalidLedgerQueryException ex, HttpServletRequest request) {
        return envelope(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidDemoRequestException.class)
    public ResponseEntity<ErrorEnvelope> handleInvalidDemoRequest(InvalidDemoRequestException ex,
                                                                  HttpServletRequest request) {
        return envelope(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", ex.getMessage(), request);
    }

    @ExceptionHandler(VerifierRequestException.class)
    public ResponseEntity<ErrorEnvelope> handleVerifierRequest(VerifierRequestException ex, HttpServletRequest request) {
        HttpStatus status = switch (ex.code()) {
            case EXTERNAL_KEY_UNKNOWN, EXTERNAL_SIGNATURE_INVALID, SIGNATURE_TIMESTAMP_OUT_OF_WINDOW ->
                    HttpStatus.UNAUTHORIZED;
            case NONCE_REPLAYED, SYSTEM_ALREADY_LOCKED, SYSTEM_NOT_LOCKED -> HttpStatus.CONFLICT;
            case PAYLOAD_TOO_LARGE -> HttpStatus.PAYLOAD_TOO_LARGE;
            case VALIDATION_ERROR -> HttpStatus.BAD_REQUEST;
        };
        return envelope(status, ex.code().name(), ex.getMessage(), request);
    }

    /** The shared DLQ operations (#258). */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorEnvelope> handleApi(ApiException ex, HttpServletRequest request) {
        return envelope(ex.getStatus(), ex.getCode(), ex.getMessage(), request);
    }

    /** As the shared handler: a client error that Spring would otherwise leave to the 500 below. */
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorEnvelope> handleMalformed(Exception ex, HttpServletRequest request) {
        return envelope(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Malformed request", request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorEnvelope> handleOther(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse framework) { // 404, 405, ... keep their own status
            HttpStatusCode code = framework.getStatusCode();
            HttpStatus status = HttpStatus.resolve(code.value());
            if (status != null && code.is4xxClientError()) {
                return envelope(status, "REQUEST_REJECTED", status.getReasonPhrase(), request);
            }
        }
        ResponseEntity<ErrorEnvelope> response =
                envelope(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Internal server error", request);
        log.error("Unhandled exception on {} traceId={}", request.getRequestURI(), response.getBody().traceId(), ex);
        return response;
    }

    private static ResponseEntity<ErrorEnvelope> envelope(HttpStatus status, String code, String message,
                                                          HttpServletRequest request) {
        String correlation = request.getHeader("X-Correlation-Id");
        return ResponseEntity.status(status).body(new ErrorEnvelope(Instant.now(), status.value(),
                status.getReasonPhrase(), code, message, request.getRequestURI(),
                StringUtils.hasText(correlation) ? correlation : UUID.randomUUID().toString()));
    }
}
