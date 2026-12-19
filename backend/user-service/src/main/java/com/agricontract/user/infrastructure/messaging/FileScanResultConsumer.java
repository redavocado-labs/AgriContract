package com.agricontract.user.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.InvalidEnvelopeException;
import com.agricontract.user.application.dto.KycFileScan;
import com.agricontract.user.application.exception.InvalidEventPayloadException;
import com.agricontract.user.application.usecase.RecordKycFileScanUseCase;
import com.agricontract.user.infrastructure.config.RabbitConfiguration;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * file.ready and file.failed (golden-flow-events.yaml fileReady, fileFailed; user-service is a consumer) for the KYC
 * documents of #748. The payload is checked against the frozen schema here: a malformed event is
 * InvalidEventPayloadException, dead-lettered without retry. Files user-service did not store are ignored by the use
 * case.
 */
@Component
@RequiredArgsConstructor
public class FileScanResultConsumer {

    static final String READY = RabbitConfiguration.FILE_READY_KEY;
    static final String FAILED = RabbitConfiguration.FILE_FAILED_KEY;
    private static final String PRODUCER = "file-service";
    private static final Set<String> READY_REQUIRED = Set.of("fileId", "uploadedBy", "ingestChannel", "contentType",
            "fileSize");
    private static final Set<String> READY_OPTIONAL = Set.of("emailMeta");
    private static final Set<String> FAILED_REQUIRED = Set.of("fileId", "uploadedBy", "ingestChannel",
            "failureReason");
    private static final Set<String> INGEST_CHANNELS = Set.of("DIRECT_UPLOAD", "EMAIL_INTAKE", "SYSTEM_GENERATED");
    private static final Pattern UUID =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    // failure_reason is VARCHAR(500) (characters, utf8mb4); the frozen schema sets no limit, so a longer reason is cut
    static final int MAX_FAILURE_REASON = 500;

    private final EventEnvelopeCodec codec;
    private final RecordKycFileScanUseCase recordScan;

    @RabbitListener(queues = RabbitConfiguration.FILE_READY_QUEUE)
    public void onReady(Message message) {
        recordScan.execute(parse(message.getBody(), READY));
    }

    @RabbitListener(queues = RabbitConfiguration.FILE_FAILED_QUEUE)
    public void onFailed(Message message) {
        recordScan.execute(parse(message.getBody(), FAILED));
    }

    static String truncate(String reason) {
        if (reason.codePointCount(0, reason.length()) <= MAX_FAILURE_REASON) {
            return reason;
        }
        return reason.substring(0, reason.offsetByCodePoints(0, MAX_FAILURE_REASON));
    }

    KycFileScan parse(byte[] body, String eventType) {
        EventEnvelope envelope;
        try {
            envelope = codec.parse(body);
        } catch (InvalidEnvelopeException | IllegalArgumentException e) {
            throw new InvalidEventPayloadException("Malformed event envelope");
        }
        if (!eventType.equals(envelope.eventType()) || !PRODUCER.equals(envelope.producer())
                || envelope.eventVersion() != 1) {
            throw new InvalidEventPayloadException("Unexpected event type, producer or version");
        }
        boolean ready = READY.equals(eventType);
        Map<String, Object> payload = envelope.payload();
        Set<String> required = ready ? READY_REQUIRED : FAILED_REQUIRED;
        Set<String> optional = ready ? READY_OPTIONAL : Set.of();
        if (payload == null || !payload.keySet().containsAll(required) || !payload.keySet().stream()
                .allMatch(key -> required.contains(key) || optional.contains(key))) {
            throw new InvalidEventPayloadException("Payload fields do not match " + eventType);
        }
        if (!(payload.get("fileId") instanceof String fileId) || !UUID.matcher(fileId).matches()) {
            throw new InvalidEventPayloadException("fileId is not a UUID");
        }
        if (!(payload.get("uploadedBy") instanceof String uploadedBy) || uploadedBy.isEmpty()) {
            throw new InvalidEventPayloadException("uploadedBy is not a non-empty string");
        }
        if (!(payload.get("ingestChannel") instanceof String channel) || !INGEST_CHANNELS.contains(channel)) {
            throw new InvalidEventPayloadException("ingestChannel is not a known channel");
        }
        String reason = null;
        if (ready) {
            if (!(payload.get("contentType") instanceof String)) {
                throw new InvalidEventPayloadException("contentType is not a string");
            }
            if (!(payload.get("fileSize") instanceof Number size) || size.doubleValue() < 0
                    || size.doubleValue() != Math.floor(size.doubleValue())) {
                throw new InvalidEventPayloadException("fileSize is not a non-negative integer");
            }
            if (payload.containsKey("emailMeta") && !(payload.get("emailMeta") instanceof Map)) {
                throw new InvalidEventPayloadException("emailMeta is not an object");
            }
        } else {
            if (!(payload.get("failureReason") instanceof String failure)) {
                throw new InvalidEventPayloadException("failureReason is not a string");
            }
            reason = truncate(failure);
        }
        return new KycFileScan(envelope.eventId().toString(), eventType, fileId.toLowerCase(), ready, reason);
    }
}
