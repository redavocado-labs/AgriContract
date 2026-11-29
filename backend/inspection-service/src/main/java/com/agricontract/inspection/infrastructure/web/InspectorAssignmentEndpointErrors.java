package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.exception.EligibilityUnavailableException;
import com.agricontract.inspection.application.exception.InspectorNotEligibleException;
import com.agricontract.web.error.ErrorEnvelope;
import com.agricontract.web.error.ErrorEnvelopeExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = InspectorAssignmentController.class)
public class InspectorAssignmentEndpointErrors extends ErrorEnvelopeExceptionHandler {
    @ExceptionHandler(InspectorNotEligibleException.class)
    ResponseEntity<ErrorEnvelope> notEligible(InspectorNotEligibleException ignored, HttpServletRequest request) {
        return envelope(HttpStatus.FORBIDDEN, "FORBIDDEN", "Inspector is not eligible", request);
    }

    @ExceptionHandler(EligibilityUnavailableException.class)
    ResponseEntity<ErrorEnvelope> unavailable(EligibilityUnavailableException ignored, HttpServletRequest request) {
        return envelope(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                "Inspector eligibility is unavailable", request);
    }
}
