package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.awaitility.Awaitility.await;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.inspection.infrastructure.client.InternalUserEligibilityClient;
import com.agricontract.inspection.infrastructure.config.AssignmentRabbitConfiguration;
import com.agricontract.inspection.infrastructure.files.FileServiceClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(properties={"SERVICE_INTERNAL_SECRET=test-service-secret","GATEWAY_INTERNAL_SECRET=test-gateway-secret",
        "VIETNAM_HOLIDAYS=2026-01-01","inspection.level2.intake-address=intake@example.org",
        "inspection.assignment.scheduler-enabled=false","inspection.dlq-monitor.enabled=false", "inspection.dead-letter-ingestion.enabled=false","agricontract.eventing.outbox.enabled=false"})
@Testcontainers @DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
class Level2CommandMessagingIntegrationTest {
    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.beans.factory.annotation.Qualifier("deadLetterIntakeContainer")
    org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer deadLetterIntake;

    @org.junit.jupiter.api.BeforeEach
    void stopDeadLetterIntakeForBrokerAssertions() { deadLetterIntake.stop(); }

    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");
    @Container static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-alpine");
    @DynamicPropertySource static void config(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url",MYSQL::getJdbcUrl);p.add("spring.datasource.username",MYSQL::getUsername);p.add("spring.datasource.password",MYSQL::getPassword);
        p.add("spring.rabbitmq.host",RABBIT::getHost);p.add("spring.rabbitmq.port",RABBIT::getAmqpPort);
        p.add("spring.rabbitmq.username",RABBIT::getAdminUsername);p.add("spring.rabbitmq.password",RABBIT::getAdminPassword);
    }
    @Autowired RabbitTemplate rabbit; @Autowired JdbcTemplate jdbc;
    @MockBean InternalUserEligibilityClient users; @MockBean FileServiceClient files;
    @Test void sharedQueueProcessesCommandDeduplicatesAndDeadLettersNonRetryableFailure() {
        when(users.get(any())).thenReturn("party@example.org");
        jdbc.update("INSERT INTO level2_inspector_allowlist (organisation_id,name,request_email,certificate_number,lookup_source,added_at) VALUES (?,'Signed Org','org@example.org','cert','BOA_VIAS',NOW(6))",Level2Fixtures.uuid());
        var event=Level2Fixtures.event(Level2Fixtures.request()); var codec=new EventEnvelopeCodec();
        var message=new Message(codec.toJson(event).getBytes(StandardCharsets.UTF_8));
        rabbit.send("agricontract.contracts",AssignmentRabbitConfiguration.LEVEL2_KEY,message);
        rabbit.send("agricontract.contracts",AssignmentRabbitConfiguration.LEVEL2_KEY,message);
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission",Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isEqualTo(2);
        });
        jdbc.update("DELETE FROM level2_inspector_allowlist");
        var invalid=Level2Fixtures.event(Level2Fixtures.request());
        rabbit.send("agricontract.contracts",AssignmentRabbitConfiguration.LEVEL2_KEY,new Message(codec.toJson(invalid).getBytes(StandardCharsets.UTF_8)));
        var dead=rabbit.receive(AssignmentRabbitConfiguration.DLQ,15000);
        assertThat(dead).isNotNull();assertThat(codec.parse(dead.getBody()).eventId()).isEqualTo(invalid.eventId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_event",Integer.class)).isEqualTo(1);
        rabbit.send("agricontract.contracts",AssignmentRabbitConfiguration.LEVEL2_KEY,new Message("{}".getBytes(StandardCharsets.UTF_8)));
        assertThat(rabbit.receive(AssignmentRabbitConfiguration.DLQ,15000)).isNotNull();
    }
}
