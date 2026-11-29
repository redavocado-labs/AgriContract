package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.*;
import com.agricontract.inspection.infrastructure.messaging.Level2CommissionOutbox;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class Level2OutboxContractTest {
    @Test void serializedEventsMatchFrozenSchemas() throws Exception {
        var writer = mock(OutboxWriter.class);
        var publisher = new Level2CommissionOutbox(writer);
        var id = UUID.randomUUID().toString();
        var fixture = Level2Fixtures.commission();
        var c = new Commission(id, fixture.request(), fixture.reportDueAt(), fixture.requestEmail());
        publisher.append(c, Level2Fixtures.recipients(c), "intake@example.org");
        var captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(writer, times(2)).append(captor.capture());
        var yaml = new ObjectMapper(new YAMLFactory());
        var json = new ObjectMapper();
        var base = Path.of(System.getProperty("contracts.directory"), "events");
        var eventRoot = (ObjectNode) yaml.readTree(base.resolve("golden-flow-events.yaml").toFile());
        var envelopeSchema = yaml.readTree(base.resolve("event-envelope.yaml").toFile());
        var definition = (ObjectNode) eventRoot.path("$defs").path("inspectionLevel2Commissioned");
        ((ArrayNode) definition.path("allOf")).set(0, envelopeSchema);
        eventRoot.remove("oneOf"); eventRoot.put("$ref", "#/$defs/inspectionLevel2Commissioned");
        var commandRoot = (ObjectNode) yaml.readTree(base.resolve("notification-commands.yaml").toFile());
        commandRoot.remove("oneOf"); commandRoot.put("$ref", "#/$defs/level2CommissionRequested");
        var factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
        var config = SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build();
        var codec = new EventEnvelopeCodec();
        var audit = json.readTree(codec.toJson(captor.getAllValues().get(0)));
        var command = json.readTree(codec.toJson(captor.getAllValues().get(1)));
        assertThat(factory.getSchema(eventRoot, config).validate(audit)).isEmpty();
        assertThat(factory.getSchema(commandRoot, config).validate(command)).isEmpty();
        assertThat(command.at("/payload/recipients/2/userId").isNull()).isTrue();
        assertThat(audit.at("/payload/commissionId").asText()).isEqualTo(id);
        assertThat(audit.path("causationId").asText()).isEqualTo(c.request().eventId());
        assertThat(command.path("causationId").asText()).isEqualTo(c.request().eventId());
        assertThat(audit.path("correlationId").asText()).isEqualTo(c.request().correlationId());
        assertThat(command.at("/payload/milestoneId").asText()).isEqualTo(c.request().milestoneId());
        assertThat(command.at("/payload/recipients")).hasSize(3);
        assertThat(command.at("/payload/contractContext/issueType").asText()).isEqualTo(c.request().issueType());
        assertThat(command.at("/payload/reportDueAt").asText()).isEqualTo(c.reportDueAt().toString());
    }
}
