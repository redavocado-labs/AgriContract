package com.agricontract.reputation.infrastructure.web;

import com.agricontract.reputation.infrastructure.messaging.DeadLetterPublisher;
import com.agricontract.reputation.infrastructure.persistence.DeadLetterOperations;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(assignableTypes = DeadLetterController.class)
public class DeadLetterExceptionHandler {
    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class,
            MissingRequestHeaderException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ErrorResponse> invalid(HttpServletRequest r) { return error(r, 400, "Bad Request", "VALIDATION_ERROR"); }
    @ExceptionHandler(SecurityException.class)
    ResponseEntity<ErrorResponse> forbidden(HttpServletRequest r) { return error(r, 403, "Forbidden", "FORBIDDEN"); }
    @ExceptionHandler(DeadLetterOperations.NotFound.class)
    ResponseEntity<ErrorResponse> missing(HttpServletRequest r) { return error(r, 404, "Not Found", "NOT_FOUND"); }
    @ExceptionHandler(DeadLetterOperations.Conflict.class)
    ResponseEntity<ErrorResponse> conflict(HttpServletRequest r, DeadLetterOperations.Conflict e) { return error(r, 409, "Conflict", e.code()); }
    @ExceptionHandler(DeadLetterPublisher.Unavailable.class)
    ResponseEntity<ErrorResponse> unavailable(HttpServletRequest r) { return error(r, 503, "Service Unavailable", "SERVICE_UNAVAILABLE"); }
    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(HttpServletRequest r) { return error(r, 500, "Internal Server Error", "INTERNAL_SERVER_ERROR"); }
    private static ResponseEntity<ErrorResponse> error(HttpServletRequest r, int status, String label, String code) {
        return ResponseEntity.status(status).body(ErrorResponse.of(r, status, label, code));
    }
}
