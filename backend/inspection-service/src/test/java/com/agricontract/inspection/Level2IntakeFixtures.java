package com.agricontract.inspection;

import com.agricontract.eventing.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.springframework.amqp.core.Message;

final class Level2IntakeFixtures {
    static final String RECEIVED = "2026-11-20T05:00:00.123456Z";
    static final String RESULT = """
        {"resultSchemaVersion":"1.0","measuredQuantityKg":100.123,"acceptedQuantityKg":99,
         "measurementStatus":"COMPLETE","actualQualityMetrics":{"commodity":"COFFEE","type":"ROBUSTA",
         "moisturePercent":12.34,"foreignMatterPercent":1,"blackBrokenBeansPercent":2},
         "determinedAt":"2026-11-20T04:00:00.123Z"}
        """;
    static Map<String,Object> email(String subject) {
        return new LinkedHashMap<>(Map.of("senderDomain","example.org","spfDkimResult","FAIL","subject",subject,"receivedAt",RECEIVED));
    }
    static Map<String,Object> ready(String file, String subject) {
        return new LinkedHashMap<>(Map.of("fileId",file,"uploadedBy","EMAIL_INTAKE","ingestChannel","EMAIL_INTAKE",
                "contentType","application/pdf","fileSize",3,"emailMeta",email(subject)));
    }
    static EventEnvelope event(String type, Map<String,Object> payload) {
        return new EventEnvelope(UUID.randomUUID(),type,1,Instant.parse(RECEIVED),"file-service",Level2Fixtures.uuid(),Level2Fixtures.uuid(),null,null,payload);
    }
    static Message message(EventEnvelope event) { return new Message(new EventEnvelopeCodec().toJson(event).getBytes(StandardCharsets.UTF_8)); }
    static String review(String decision, String commission) {
        return "{\"decision\":\""+decision+"\",\"commissionId\":\""+commission+"\",\"normalizedResult\":"+RESULT+"}";
    }
}
