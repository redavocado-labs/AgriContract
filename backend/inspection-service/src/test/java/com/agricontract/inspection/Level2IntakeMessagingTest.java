package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.awaitility.Awaitility.await;
import static com.agricontract.inspection.Level2IntakeFixtures.*;
import com.agricontract.inspection.infrastructure.config.Level2FileRabbitConfiguration;
import com.agricontract.inspection.infrastructure.files.FileServiceClient;
import com.agricontract.inspection.infrastructure.messaging.Level2FilesExchangeBinder;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.*;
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
        "VIETNAM_HOLIDAYS=2026-01-01","inspection.assignment.scheduler-enabled=false","inspection.dlq-monitor.enabled=false", "inspection.dead-letter-ingestion.enabled=false",
        "inspection.level2.files-bind-retry-interval=PT1S","agricontract.eventing.outbox.enabled=false"})
@Testcontainers @DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
class Level2IntakeMessagingTest {
    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.beans.factory.annotation.Qualifier("deadLetterIntakeContainer")
    org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer deadLetterIntake;

    @org.junit.jupiter.api.BeforeEach
    void stopDeadLetterIntakeForBrokerAssertions() { deadLetterIntake.stop(); }

    @Container static final MySQLContainer<?> MYSQL=new MySQLContainer<>("mysql:8.0.42");
    @Container static final RabbitMQContainer RABBIT=new RabbitMQContainer("rabbitmq:3.13-alpine");
    @DynamicPropertySource static void config(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url",MYSQL::getJdbcUrl);p.add("spring.datasource.username",MYSQL::getUsername);p.add("spring.datasource.password",MYSQL::getPassword);
        p.add("spring.rabbitmq.host",RABBIT::getHost);p.add("spring.rabbitmq.port",RABBIT::getAmqpPort);p.add("spring.rabbitmq.username",RABBIT::getAdminUsername);p.add("spring.rabbitmq.password",RABBIT::getAdminPassword);
    }
    @Autowired RabbitTemplate rabbit;@Autowired JdbcTemplate jdbc;@Autowired Level2FilesExchangeBinder binder;
    @MockBean FileServiceClient files;
    @Test void fileExchangeDeliversDeduplicatesRetriesAndDeadLettersInvalidEvents() {
        // Fixture represents the File Service's ownership of the exchange, including late startup.
        var admin=new RabbitAdmin(rabbit);admin.declareExchange(new TopicExchange(Level2FileRabbitConfiguration.FILES_EXCHANGE,true,false));binder.bindWhenDeclared();
        String file=Level2Fixtures.uuid();when(files.getReady(file)).thenThrow(new FileServiceClient.Unavailable("transient")).thenReturn(new byte[]{1,2,3});
        var delivery=message(event("file.ready",ready(file,"report")));
        rabbit.send(Level2FileRabbitConfiguration.FILES_EXCHANGE,"file.ready",delivery);rabbit.send(Level2FileRabbitConfiguration.FILES_EXCHANGE,"file.ready",delivery);
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report",Integer.class)).isEqualTo(1));
        verify(files,times(2)).getReady(file);
        var p=email("Case ID: EXT-42");p.put("snippet","Acknowledged");var notice=message(event("file.email_notice",p));
        rabbit.send(Level2FileRabbitConfiguration.FILES_EXCHANGE,"file.email_notice",notice);rabbit.send(Level2FileRabbitConfiguration.FILES_EXCHANGE,"file.email_notice",notice);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_email_notice",Integer.class)).isEqualTo(1));
        var invalid=ready(Level2Fixtures.uuid(),"private");invalid.put("reportFileHash","forged");
        rabbit.send(Level2FileRabbitConfiguration.FILES_EXCHANGE,"file.ready",message(event("file.ready",invalid)));
        assertThat(rabbit.receive(Level2FileRabbitConfiguration.READY_QUEUE+".dlq",15000)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_file_receipt",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isZero();
    }
}
