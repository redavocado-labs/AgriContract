package com.agricontract.escrow.infrastructure.web;

import com.agricontract.eventing.deadletter.DeadLetterController;
import com.agricontract.web.error.ErrorEnvelopeExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** The shared ErrorEnvelope for the DLQ operations (#258); EscrowStatementErrors covers only escrow's own reads. */
@RestControllerAdvice(assignableTypes = DeadLetterController.class)
public class DeadLetterErrors extends ErrorEnvelopeExceptionHandler {
}
