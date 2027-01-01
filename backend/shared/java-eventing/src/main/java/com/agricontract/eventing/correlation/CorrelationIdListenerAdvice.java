package com.agricontract.eventing.correlation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.amqp.core.Message;

import java.io.IOException;

/**
 * Keeps the envelope's correlationId in the MDC while a listener handles the message, retries included. Without a
 * usable correlationId the eventId stands in (D61). A body that cannot be read has neither; the listener itself
 * rejects it.
 */
class CorrelationIdListenerAdvice implements MethodInterceptor {

    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        try (CorrelationIds.Scope ignored = CorrelationIds.open(idOf(invocation.getArguments()))) {
            return invocation.proceed();
        }
    }

    /** The container calls invokeListener(channel, message). */
    private String idOf(Object[] arguments) {
        for (Object argument : arguments) {
            if (argument instanceof Message message) {
                return idOf(message.getBody());
            }
        }
        return null;
    }

    private String idOf(byte[] body) {
        try {
            JsonNode envelope = mapper.readTree(body);
            if (envelope == null) {
                return null;
            }
            String correlationId = envelope.path("correlationId").textValue();
            return CorrelationIds.isValid(correlationId) ? correlationId : envelope.path("eventId").textValue();
        } catch (IOException unreadable) {
            return null;
        }
    }
}
