package com.agricontract.reputation.infrastructure.web;

import com.agricontract.eventing.deadletter.DeadLetterController;
import com.agricontract.web.error.ErrorEnvelopeExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Registers the shared error envelopes for the shared DLQ controller only. */
@RestControllerAdvice(assignableTypes = DeadLetterController.class)
public class DeadLetterErrors extends ErrorEnvelopeExceptionHandler { }
