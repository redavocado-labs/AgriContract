package com.agricontract.reputation.infrastructure.web;

import com.agricontract.reputation.application.usecase.ManageGovernanceActions.Conflict;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions.NotFound;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions.Unavailable;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(assignableTypes = GovernanceController.class)
public class GovernanceExceptionHandler {
    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class,
            MissingRequestHeaderException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorResponse> badRequest(HttpServletRequest request) {
        return error(request, 400, "Bad Request", "VALIDATION_ERROR");
    }
    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<ErrorResponse> forbidden(HttpServletRequest request) {
        return error(request, 403, "Forbidden", "FORBIDDEN");
    }
    @ExceptionHandler(NotFound.class)
    public ResponseEntity<ErrorResponse> notFound(HttpServletRequest request) {
        return error(request, 404, "Not Found", "NOT_FOUND");
    }
    @ExceptionHandler(Conflict.class)
    public ResponseEntity<ErrorResponse> conflict(HttpServletRequest request) {
        return error(request, 409, "Conflict", "CONFLICT");
    }
    @ExceptionHandler(Unavailable.class)
    public ResponseEntity<ErrorResponse> unavailable(HttpServletRequest request) {
        return error(request, 503, "Service Unavailable", "SERVICE_UNAVAILABLE");
    }
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> unexpected(HttpServletRequest request) {
        return error(request, 500, "Internal Server Error", "INTERNAL_SERVER_ERROR");
    }
    private static ResponseEntity<ErrorResponse> error(HttpServletRequest request, int status, String label, String code) {
        return ResponseEntity.status(status).body(ErrorResponse.of(request, status, label, code));
    }
}
