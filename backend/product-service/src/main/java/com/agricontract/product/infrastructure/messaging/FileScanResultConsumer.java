package com.agricontract.product.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.InvalidEnvelopeException;
import com.agricontract.product.application.dto.PlotFileScan;
import com.agricontract.product.application.exception.InvalidEventPayloadException;
import com.agricontract.product.application.usecase.RecordPlotFileScanUseCase;
import com.agricontract.product.infrastructure.config.RabbitMQConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * file.ready and file.failed (golden-flow-events.yaml fileReady, fileFailed; product-service is a consumer since D104)
 * for the cadastral extracts of UC10. The payload is checked against the frozen schema here: a malformed event is
 * InvalidEventPayloadException, dead-lettered without retry. Files product-service did not store are ignored by the
 * use case.
 */
@Component
@RequiredArgsConstructor
public class FileScanResultConsumer {

    static final String READY = "file.ready";
    static final String FAILED = "file.failed";
    private static final String PRODUCER = "file-service";
    private static final Set<String> READY_REQUIRED = Set.of("fileId", "uploadedBy", "ingestChannel", "contentType",
            "fileSize");
    private static final Set<String> READY_OPTIONAL = Set.of("emailMeta");
    private static final Set<String> FAILED_REQUIRED = Set.of("fileId", "uploadedBy", "ingestChannel",
            "failureReason");
    private static final Set<String> INGEST_CHANNELS = Set.of("DIRECT_UPLOAD", "EMAIL_INTAKE", "SYSTEM_GENERATED");
    private static final Pattern UUID =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private final EventEnvelopeCodec codec;
    private final RecordPlotFileScanUseCase recordScan;

    @RabbitListener(queues = RabbitMQConfig.FILE_READY_QUEUE)
    public void onReady(Message message) {
        recordScan.execute(parse(message.getBody(), READY));
    }

    @RabbitListener(queues = RabbitMQConfig.FILE_FAILED_QUEUE)
    public void onFailed(Message message) {
        recordScan.execute(parse(message.getBody(), FAILED));
    }

    // failure_reason is VARCHAR(500) (characters, utf8mb4); the frozen schema sets no limit, so a longer reason is cut
    static final int MAX_FAILURE_REASON = 500;

    static String truncate(String reason) {
        if (reason.codePointCount(0, reason.length()) <= MAX_FAILURE_REASON) {
            return reason;
        }
        return reason.substring(0, reason.offsetByCodePoints(0, MAX_FAILURE_REASON));
    }

    PlotFileScan parse(byte[] body, String eventType) {
        EventEnvelope envelope;
        try {
            envelope = codec.parse(body);
        } catch (InvalidEnvelopeException | IllegalArgumentException e) {
            throw new InvalidEventPayloadException("Malformed event envelope", e);
        }
        if (!eventType.equals(envelope.eventType()) || !PRODUCER.equals(envelope.producer())
                || envelope.eventVersion() != 1) {
            throw new InvalidEventPayloadException("Unexpected event type, producer or version", null);
        }
        boolean ready = READY.equals(eventType);
        Map<String, Object> payload = envelope.payload();
        Set<String> required = ready ? READY_REQUIRED : FAILED_REQUIRED;
        Set<String> optional = ready ? READY_OPTIONAL : Set.of();
        if (payload == null || !payload.keySet().containsAll(required) || !payload.keySet().stream()
                .allMatch(key -> required.contains(key) || optional.contains(key))) {
            throw new InvalidEventPayloadException("Payload fields do not match " + eventType, null);
        }
        if (!(payload.get("fileId") instanceof String fileId) || !UUID.matcher(fileId).matches()) {
            throw new InvalidEventPayloadException("fileId is not a UUID", null);
        }
        if (!(payload.get("uploadedBy") instanceof String uploadedBy) || uploadedBy.isEmpty()) {
            throw new InvalidEventPayloadException("uploadedBy is not a non-empty string", null);
        }
        if (!(payload.get("ingestChannel") instanceof String channel) || !INGEST_CHANNELS.contains(channel)) {
            throw new InvalidEventPayloadException("ingestChannel is not a known channel", null);
        }
        String reason = null;
        if (ready) {
            if (!(payload.get("contentType") instanceof String)) {
                throw new InvalidEventPayloadException("contentType is not a string", null);
            }
            if (!(payload.get("fileSize") instanceof Number size) || size.doubleValue() < 0
                    || size.doubleValue() != Math.floor(size.doubleValue())) {
                throw new InvalidEventPayloadException("fileSize is not a non-negative integer", null);
            }
            if (payload.containsKey("emailMeta") && !(payload.get("emailMeta") instanceof Map)) {
                throw new InvalidEventPayloadException("emailMeta is not an object", null);
            }
        } else {
            if (!(payload.get("failureReason") instanceof String failure)) {
                throw new InvalidEventPayloadException("failureReason is not a string", null);
            }
            reason = truncate(failure);
        }
        return new PlotFileScan(envelope.eventId(), eventType, fileId.toLowerCase(), ready, reason);
    }
}
