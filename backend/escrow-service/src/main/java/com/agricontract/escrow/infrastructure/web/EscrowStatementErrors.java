package com.agricontract.escrow.infrastructure.web;

import com.agricontract.escrow.application.exception.BankLedgerUnavailableException;
import com.agricontract.escrow.application.exception.ContractEscrowNotFoundException;
import com.agricontract.escrow.application.exception.NotAContractPartyException;
import com.agricontract.web.error.ErrorEnvelope;
import com.agricontract.web.error.ErrorEnvelopeExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.io.IOException;

@RestControllerAdvice(assignableTypes = {EscrowStatementController.class, EscrowReadController.class})
@RequiredArgsConstructor
public class EscrowStatementErrors extends ErrorEnvelopeExceptionHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException {
        ResponseEntity<ErrorEnvelope> denial = handleAccessDenied(ex, request);
        response.setStatus(denial.getStatusCode().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), denial.getBody());
    }

    @ExceptionHandler(BankLedgerUnavailableException.class)
    public ResponseEntity<ErrorEnvelope> bankUnavailable(HttpServletRequest request) {
        return envelope(HttpStatus.SERVICE_UNAVAILABLE, "BANK_LEDGER_UNAVAILABLE",
                "Bank ledger is temporarily unavailable", request);
    }

    @ExceptionHandler(ContractEscrowNotFoundException.class)
    public ResponseEntity<ErrorEnvelope> notFound(HttpServletRequest request) {
        return envelope(HttpStatus.NOT_FOUND, "CONTRACT_ESCROW_NOT_FOUND", "No escrow for this contract", request);
    }

    @ExceptionHandler(NotAContractPartyException.class)
    public ResponseEntity<ErrorEnvelope> notAParty(NotAContractPartyException ex, HttpServletRequest request) {
        return envelope(HttpStatus.FORBIDDEN, "FORBIDDEN", ex.getMessage(), request);
    }

    @Override
    public ResponseEntity<ErrorEnvelope> handleMalformed(Exception ex, HttpServletRequest request) {
        return envelope(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                "A parameter is missing or malformed", request);
    }

    @Override
    protected ResponseEntity<ErrorEnvelope> envelope(HttpStatus status, String code, String message,
                                                     HttpServletRequest request) {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON)
                .body(super.envelope(status, code, message, request).getBody());
    }
}
