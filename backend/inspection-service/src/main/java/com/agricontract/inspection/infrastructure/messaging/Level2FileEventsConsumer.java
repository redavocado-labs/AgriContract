package com.agricontract.inspection.infrastructure.messaging;

import com.agricontract.eventing.*;
import com.agricontract.inspection.application.exception.InvalidEventPayloadException;
import com.agricontract.inspection.application.port.Level2IntakeStore.Email;
import com.agricontract.inspection.application.usecase.Level2ReportIntake;
import com.agricontract.inspection.infrastructure.config.Level2FileRabbitConfiguration;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class Level2FileEventsConsumer {
    private static final Set<String> FILE_REQUIRED = Set.of("fileId", "uploadedBy", "ingestChannel", "contentType", "fileSize");
    private static final Set<String> FILE_FIELDS = Set.of("fileId", "uploadedBy", "ingestChannel", "contentType", "fileSize", "emailMeta");
    private static final Set<String> EMAIL_FIELDS = Set.of("senderDomain", "spfDkimResult", "subject", "receivedAt");
    private static final Set<String> NOTICE_FIELDS = Set.of("senderDomain", "spfDkimResult", "subject", "snippet", "receivedAt");
    private final EventEnvelopeCodec codec;
    private final Level2ReportIntake intake;
    private final ObjectMapper json;
    public Level2FileEventsConsumer(EventEnvelopeCodec codec, Level2ReportIntake intake, ObjectMapper json) {
        this.codec = codec; this.intake = intake; this.json = json;
    }
    @RabbitListener(queues={Level2FileRabbitConfiguration.READY_QUEUE, Level2FileRabbitConfiguration.NOTICE_QUEUE})
    public void accept(Message message) {
        EventEnvelope event;
        Email email = null;
        String file = null, snippet = null, source;
        try {
            event = codec.parse(message.getBody());
            if (!event.producer().equals("file-service") || event.eventVersion() != 1) invalid();
            var p = event.payload();
            if (event.eventType().equals("file.ready")) {
                if (!FILE_FIELDS.containsAll(p.keySet()) || !p.keySet().containsAll(FILE_REQUIRED)) invalid();
                file = text(p, "fileId");
                if (!UUID.fromString(file).toString().equals(file)) invalid();
                if (text(p, "uploadedBy").isEmpty()) invalid();
                text(p, "contentType");
                var size = p.get("fileSize");
                if (!(size instanceof Integer || size instanceof Long || size instanceof java.math.BigInteger)
                        || new java.math.BigInteger(size.toString()).signum() < 0) invalid();
                String channel = text(p, "ingestChannel");
                if (!Set.of("EMAIL_INTAKE", "DIRECT_UPLOAD", "SYSTEM_GENERATED").contains(channel)) invalid();
                if (p.containsKey("emailMeta")) {
                    if (!(p.get("emailMeta") instanceof Map<?,?> meta) || !meta.keySet().equals(EMAIL_FIELDS)) invalid();
                    email = email((Map<?,?>) p.get("emailMeta"));
                }
                if (!channel.equals("EMAIL_INTAKE")) return;
                if (email == null) invalid();
            } else if (event.eventType().equals("file.email_notice")) {
                if (!p.keySet().equals(NOTICE_FIELDS)) invalid();
                email = email(p); snippet = text(p, "snippet");
                if (snippet.codePointCount(0, snippet.length()) > 200) invalid();
            } else invalid();
            source = json.writeValueAsString(p);
        } catch (InvalidEnvelopeException | IllegalArgumentException | java.time.DateTimeException
                 | com.fasterxml.jackson.core.JsonProcessingException invalid) {
            // No payload, subject, sender, parsing exception or cause is logged on the public retry path.
            throw new InvalidEventPayloadException("Invalid Level 2 file event; inspect the restricted DLQ");
        }
        // File/DB failures escape as retryable; the transaction rolls back receipts and pending writes together.
        if (file != null) intake.attachment(event.eventId().toString(), file, email, source);
        else intake.notice(event.eventId().toString(), email, snippet, source);
    }
    private static Email email(Map<?,?> p) {
        String domain = text(p, "senderDomain"), spf = text(p, "spfDkimResult"), subject = text(p, "subject"), received = text(p, "receivedAt");
        if (!Set.of("PASS", "FAIL", "NONE").contains(spf)) invalid();
        OffsetDateTime.parse(received);
        return new Email(domain, spf, subject, received);
    }
    private static String text(Map<?,?> p, String key) {
        if (!(p.get(key) instanceof String s)) throw new IllegalArgumentException("Invalid field");
        return s;
    }
    private static void invalid() { throw new IllegalArgumentException("Invalid file event"); }
}
