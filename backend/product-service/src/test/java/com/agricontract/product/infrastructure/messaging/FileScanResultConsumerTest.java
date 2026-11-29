package com.agricontract.product.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.product.application.dto.PlotFileScan;
import com.agricontract.product.application.exception.InvalidEventPayloadException;
import com.agricontract.product.application.usecase.RecordPlotFileScanUseCase;
import com.agricontract.product.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/** file.ready / file.failed as frozen in golden-flow-events.yaml, parsed for UC10 (#723). */
class FileScanResultConsumerTest {

    private static final String FILE = "7c9e6679-7425-40de-944b-e07fc1f90ae7";
    private final FileScanResultConsumer consumer =
            new FileScanResultConsumer(new EventEnvelopeCodec(), mock(RecordPlotFileScanUseCase.class));

    private static String envelope(String type, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"occurredAt":"2026-11-29T03:00:00Z",
                 "producer":"file-service","aggregateId":"%s","correlationId":"%s","causationId":null,"payload":%s}"""
                .formatted(UUID.randomUUID(), type, FILE, UUID.randomUUID(), payload);
    }

    private static final String READY = """
            {"fileId":"%s","uploadedBy":"seller-1","ingestChannel":"DIRECT_UPLOAD","contentType":"application/pdf",
             "fileSize":1024}""".formatted(FILE);
    private static final String FAILED = """
            {"fileId":"%s","uploadedBy":"seller-1","ingestChannel":"DIRECT_UPLOAD","failureReason":"VIRUS_DETECTED"}"""
            .formatted(FILE);

    @Test
    void frozenFileReady_isAReadyScan() throws Exception {
        String json = envelope("file.ready", READY);
        FrozenSchemas.assertEvent("fileReady", new ObjectMapper().readTree(json));

        PlotFileScan scan = consumer.parse(json.getBytes(StandardCharsets.UTF_8), "file.ready");

        assertThat(scan.ready()).isTrue();
        assertThat(scan.fileId()).isEqualTo(FILE);
        assertThat(scan.eventType()).isEqualTo("file.ready");
    }

    @Test
    void frozenFileFailed_isAFailedScanWithItsReason() throws Exception {
        String json = envelope("file.failed", FAILED);
        FrozenSchemas.assertEvent("fileFailed", new ObjectMapper().readTree(json));

        PlotFileScan scan = consumer.parse(json.getBytes(StandardCharsets.UTF_8), "file.failed");

        assertThat(scan.ready()).isFalse();
        assertThat(scan.failureReason()).isEqualTo("VIRUS_DETECTED");
    }

    @Test
    void malformedEvents_areRejectedWithoutRetry() {
        String unknownField = READY.replace("\"fileSize\":1024", "\"fileSize\":1024,\"extra\":1");
        for (String json : new String[]{
                envelope("file.ready", unknownField),
                envelope("file.ready", READY.replace(FILE, "not-a-uuid")),
                envelope("file.failed", READY),
                "not json"}) {
            String type = json.contains("file.failed") ? "file.failed" : "file.ready";
            assertThatThrownBy(() -> consumer.parse(json.getBytes(StandardCharsets.UTF_8), type))
                    .isInstanceOf(InvalidEventPayloadException.class);
        }
    }

    // the schema allows any length; the event is kept, with its reason cut to the 500 characters the columns hold
    @Test
    void longFailureReason_isCutTo500Characters_notRejected() throws Exception {
        String longReason = "Ở".repeat(400) + "x".repeat(400);
        String json = envelope("file.failed", FAILED.replace("VIRUS_DETECTED", longReason));
        FrozenSchemas.assertEvent("fileFailed", new ObjectMapper().readTree(json));

        PlotFileScan scan = consumer.parse(json.getBytes(StandardCharsets.UTF_8), "file.failed");

        assertThat(scan.failureReason().codePointCount(0, scan.failureReason().length())).isEqualTo(500);
        assertThat(scan.failureReason()).isEqualTo(longReason.substring(0, 500));
    }
}
