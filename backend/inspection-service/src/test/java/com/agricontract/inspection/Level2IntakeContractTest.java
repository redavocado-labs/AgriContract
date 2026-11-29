package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.agricontract.inspection.Level2IntakeFixtures.*;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.inspection.application.exception.*;
import com.agricontract.inspection.application.usecase.*;
import com.agricontract.inspection.infrastructure.messaging.Level2FileEventsConsumer;
import com.agricontract.inspection.infrastructure.config.Level2IntakeConfiguration;
import com.agricontract.inspection.infrastructure.web.Level2ReviewRequestParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Message;

class Level2IntakeContractTest {
    private final Level2ReportIntake intake=mock(Level2ReportIntake.class);
    private final Level2FileEventsConsumer consumer=new Level2FileEventsConsumer(new EventEnvelopeCodec(),intake,new ObjectMapper());
    @Test void strictEventPayloadsRejectMissingAndAdditionalFieldsWithoutLeakingValues() {
        var payload=ready(Level2Fixtures.uuid(),"private subject");payload.put("reportFileHash","forged");
        assertThatThrownBy(() -> consumer.accept(message(event("file.ready",payload)))).isInstanceOf(InvalidEventPayloadException.class).hasMessageNotContaining("private");
        payload.remove("reportFileHash");payload.remove("emailMeta");
        assertThatThrownBy(() -> consumer.accept(message(event("file.ready",payload)))).isInstanceOf(InvalidEventPayloadException.class);
        var meta=email("private subject");meta.put("senderAddress","private@example.org");payload.put("emailMeta",meta);
        assertThatThrownBy(() -> consumer.accept(message(event("file.ready",payload)))).isInstanceOf(InvalidEventPayloadException.class);
        verifyNoInteractions(intake);
    }
    @ParameterizedTest @ValueSource(strings={"{}","{\"eventId\":null}","{\"eventId\":1}","[]"})
    void malformedEnvelopesAreNonRetryable(String raw) {
        assertThatThrownBy(() -> consumer.accept(new Message(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8)))).isInstanceOf(InvalidEventPayloadException.class);
        verifyNoInteractions(intake);
    }
    @Test void directAndGeneratedFilesDoNotEnterLevel2Intake() {
        for(String channel:List.of("DIRECT_UPLOAD","SYSTEM_GENERATED")) {
            var payload=ready(Level2Fixtures.uuid(),"ignored");payload.remove("emailMeta");payload.put("ingestChannel",channel);
            consumer.accept(message(event("file.ready",payload)));
        }verifyNoInteractions(intake);
    }
    @ParameterizedTest @ValueSource(strings={"PASS","FAIL","NONE"})
    void authenticationEvidenceIsNeverAnAutomaticRejection(String spf) {
        var payload=ready(Level2Fixtures.uuid(),"report");var meta=email("report");meta.put("spfDkimResult",spf);payload.put("emailMeta",meta);
        consumer.accept(message(event("file.ready",payload)));verify(intake).attachment(anyString(),anyString(),argThat(e -> e.spfDkimResult().equals(spf)),anyString());
    }
    @Test void malformedNoticeAndFileSizeAreNonRetryable() {
        var notice=email("ack");notice.put("snippet","x".repeat(201));
        assertThatThrownBy(() -> consumer.accept(message(event("file.email_notice",notice)))).isInstanceOf(InvalidEventPayloadException.class);
        for(Object size:List.of(-1,1.5,"3")) {var payload=ready(Level2Fixtures.uuid(),"report");payload.put("fileSize",size);
            assertThatThrownBy(() -> consumer.accept(message(event("file.ready",payload)))).isInstanceOf(InvalidEventPayloadException.class);}
        verifyNoInteractions(intake);
    }
    @ParameterizedTest @ValueSource(strings={"{\"caseId\":null}","{\"caseId\":123}","{\"caseId\":\"a\",\"caseId\":\"b\"}","{\"caseId\":\"a\",\"actorId\":\"forged\"}","{} {}"})
    void caseRequestsRejectNullsCoercionDuplicatesAndActorSpoofing(String body) {
        assertThatThrownBy(() -> new Level2ReviewRequestParser().caseId(body)).isInstanceOf(Level2IntakeException.class);
    }
    @Test void bothProductionContractBoundariesFailClosed() throws Exception {
        // Package-private bean factories are invoked reflectively solely to test production defaults.
        var config=new Level2IntakeConfiguration();
        for(String name:List.of("level2CurrentReviewContext","level2HashComposition")) {
            var method=Level2IntakeConfiguration.class.getDeclaredMethod(name);method.setAccessible(true);Object boundary=method.invoke(config);
            if(boundary instanceof com.agricontract.inspection.application.port.Level2ReviewContracts.CurrentContext c)
                assertThatThrownBy(() -> c.requireReviewable(null)).hasMessage("DEPENDENCY_UNAVAILABLE");
            else assertThatThrownBy(((com.agricontract.inspection.application.port.Level2ReviewContracts.HashComposition)boundary)::requireApprovedEncoding).hasMessage("DEPENDENCY_UNAVAILABLE");
        }
    }
    @Test void requestNormalizationReusesExistingCanonicalResultHash() {
        var parser=new Level2ReviewRequestParser();String c=Level2Fixtures.uuid();
        var a=parser.review(review("APPROVE",c)).normalizedResult();
        var b=parser.review(review("APPROVE",c).replace("100.123","100.1230").replace("12.34","12.340")).normalizedResult();
        var hashes=new com.agricontract.inspection.domain.service.InspectionHashes(new com.agricontract.inspection.infrastructure.hashing.JcsCanonicalizer());
        assertThat(hashes.calculateResultHash(a)).isEqualTo(hashes.calculateResultHash(b));
        assertThatThrownBy(() -> parser.review(review("APPROVE",c).replace("COFFEE","RICE"))).isInstanceOf(Level2IntakeException.class);
        assertThatThrownBy(() -> parser.review(review("APPROVE",c).replace("100.123","100.1234"))).isInstanceOf(Level2IntakeException.class);
    }
}
