package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.exception.Level2OperationException;
import jakarta.servlet.http.HttpServletRequest;
import com.agricontract.web.error.ErrorEnvelope;
import com.agricontract.web.error.ErrorEnvelopeExceptionHandler;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice(assignableTypes = {ReportFileReadController.class, ReportFileUploadController.class, ReportSubmissionController.class, Level2Controller.class, Level2IntakeController.class, InspectorReportController.class, StaffInspectionController.class, InspectionAssignmentDeclineController.class})
public class ReportEndpointErrors extends ErrorEnvelopeExceptionHandler {
    @ExceptionHandler(com.agricontract.inspection.application.exception.EligibilityUnavailableException.class)
    ResponseEntity<ErrorEnvelope> profileUnavailable(HttpServletRequest request) {
        return envelope(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", "Inspector profile unavailable", request);
    }

    @ExceptionHandler(com.agricontract.inspection.application.exception.Level2IntakeException.class)
    ResponseEntity<ErrorEnvelope> level2(com.agricontract.inspection.application.exception.Level2IntakeException failure, HttpServletRequest request) {
        return envelope(HttpStatus.valueOf(failure.status()), failure.code(), failure.code(), request);
    }
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ErrorEnvelope> error(ResponseStatusException failure, HttpServletRequest request) {
        int status = failure.getStatusCode().value();
        String reason = failure.getReason();
        String code = reason != null && reason.matches("[A-Z][A-Z0-9_]*") ? reason : switch (status) {
            case 403 -> "FORBIDDEN";
            case 409 -> "REPORT_STATE_CONFLICT";
            case 503 -> "DEPENDENCY_UNAVAILABLE";
            default -> "VALIDATION_ERROR";
        };
        String message = reason == null ? "Request failed" : reason;
        var http = HttpStatus.resolve(status);
        return envelope(http == null ? HttpStatus.INTERNAL_SERVER_ERROR : http, code, message, request);
    }

    @ExceptionHandler(Level2OperationException.class)
    ResponseEntity<ErrorEnvelope> level2(Level2OperationException failure,
                                        HttpServletRequest request) {
        var status = switch (failure.code()) {
            case UNAUTHORIZED -> HttpStatus.UNAUTHORIZED;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case VALIDATION_ERROR -> HttpStatus.BAD_REQUEST;
            case LEVEL2_ORG_EXISTS, IDEMPOTENCY_KEY_REUSED, ASSIGNMENT_STATE_CONFLICT -> HttpStatus.CONFLICT;
            case LEVEL2_ORG_NOT_FOUND, LEVEL2_ORG_NOT_ALLOWED, LEVEL2_COMMISSION_NOT_FOUND, REPORT_NOT_FOUND, ASSIGNMENT_NOT_FOUND -> HttpStatus.NOT_FOUND;
        };
        return envelope(status,failure.code().name(),failure.code().name(),request);
    }

    @Override
    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingRequestHeaderException.class})
    public ResponseEntity<ErrorEnvelope> handleMalformed(Exception failure, HttpServletRequest request) {
        // Preserve the existing Level 2 validation code for well-formed JSON with invalid fields/types.
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof Level2HttpDtos.InvalidShape) {
                return envelope(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR","VALIDATION_ERROR",request);
            }
        }
        return super.handleMalformed(failure,request);
    }
}
