package com.agricontract.user.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.user.application.dto.KycFileScan;
import com.agricontract.user.application.exception.InvalidEventPayloadException;
import com.agricontract.user.application.usecase.RecordKycFileScanUseCase;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

// file.ready / file.failed checked against golden-flow-events.yaml fileReady / fileFailed (#748).
class FileScanResultConsumerTest {

    private static final String FILE_ID = "6F1C1D52-0E1B-4D7A-9C1E-1B2C3D4E5F60";

    private final FileScanResultConsumer consumer = new FileScanResultConsumer(
            new EventEnvelopeCodec(),
            mock(RecordKycFileScanUseCase.class));

    @Test
    void ready_parsesTheFile_lowercased() {
        String eventId = UUID.randomUUID().toString();
        KycFileScan scan = consumer.parse(envelope(eventId, "file.ready", "file-service", """
                {"fileId":"%s","uploadedBy":"seller-1","ingestChannel":"DIRECT_UPLOAD","contentType":"application/pdf","fileSize":12}
                """.formatted(FILE_ID)), "file.ready");

        assertThat(scan).isEqualTo(new KycFileScan(eventId, "file.ready", FILE_ID.toLowerCase(), true, null));
    }

    @Test
    void failed_keepsItsReason_cutTo500Characters() {
        String reason = "x".repeat(600);
        KycFileScan scan = consumer.parse(envelope(UUID.randomUUID().toString(), "file.failed", "file-service", """
                {"fileId":"%s","uploadedBy":"seller-1","ingestChannel":"DIRECT_UPLOAD","failureReason":"%s"}
                """.formatted(FILE_ID, reason)), "file.failed");

        assertThat(scan.ready()).isFalse();
        assertThat(scan.failureReason()).hasSize(500);
    }

    @Test
    void wrongProducerTypeOrFields_areDeadLettered() {
        String ok = """
                {"fileId":"%s","uploadedBy":"seller-1","ingestChannel":"DIRECT_UPLOAD","contentType":"application/pdf","fileSize":12}
                """.formatted(FILE_ID);
        assertInvalid(envelope(UUID.randomUUID().toString(), "file.ready", "product-service", ok), "file.ready");
        assertInvalid(envelope(UUID.randomUUID().toString(), "file.failed", "file-service", ok), "file.ready");
        assertInvalid(envelope(UUID.randomUUID().toString(), "file.ready", "file-service", """
                {"fileId":"%s","uploadedBy":"seller-1","ingestChannel":"DIRECT_UPLOAD","contentType":"application/pdf","fileSize":12,"extra":1}
                """.formatted(FILE_ID)), "file.ready");
        assertInvalid(envelope(UUID.randomUUID().toString(), "file.ready", "file-service", """
                {"fileId":"not-a-uuid","uploadedBy":"seller-1","ingestChannel":"DIRECT_UPLOAD","contentType":"application/pdf","fileSize":12}
                """), "file.ready");
        assertInvalid(envelope(UUID.randomUUID().toString(), "file.ready", "file-service", """
                {"fileId":"%s","uploadedBy":"seller-1","ingestChannel":"FAX","contentType":"application/pdf","fileSize":12}
                """.formatted(FILE_ID)), "file.ready");
        assertInvalid("not json".getBytes(StandardCharsets.UTF_8), "file.ready");
    }

    private void assertInvalid(byte[] body, String eventType) {
        assertThatThrownBy(() -> consumer.parse(body, eventType)).isInstanceOf(InvalidEventPayloadException.class);
    }

    private static byte[] envelope(String eventId, String eventType, String producer, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"producer":"%s","aggregateId":"file-1","occurredAt":"2026-12-19T03:00:00Z","payload":%s}
                """.formatted(eventId, eventType, producer, payload.strip()).getBytes(StandardCharsets.UTF_8);
    }
}
