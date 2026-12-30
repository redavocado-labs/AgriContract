package com.agricontract.rfq.infrastructure.messaging;

import com.agricontract.rfq.infrastructure.FrozenSchemas;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.lifecycle.Startables;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DLQ replay (#1086) through rfq-service's own migrations, topology, consumers and security chain. The messages are
 * off the event contract, so every delivery fails; the rules themselves are tested in java-eventing.
 */
@SpringBootTest(properties = {
        "spring.flyway.url=", "spring.flyway.user=", "spring.flyway.password=",
        "RFQ_DB_USERNAME=unused", "RFQ_DB_PASSWORD=unused", "RABBITMQ_USERNAME=unused", "RABBITMQ_PASSWORD=unused",
        "gateway.internal-secret=test-gateway-secret", "service.internal-secret=test-service-secret",
        "rfq.jobs.enabled=false", "agricontract.eventing.outbox.enabled=false"
})
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class DeadLetterFlowIntegrationTest {

    private static final String PLAIN_QUEUE = "rfq-svc.listing.changed";
    private static final String APPROVAL_QUEUE = "rfq-svc.contract.terminated";
    private static final String MESSAGES = "/api/v1/admin/dlq/rfq/messages";
    private static final String OPERATOR = UUID.randomUUID().toString();
    private static final String ADMIN = UUID.randomUUID().toString();
    private static final Duration WAIT = Duration.ofSeconds(20);
    private static final ObjectMapper JSON = new ObjectMapper();

    // Not @Container: started once and removed by Ryuk at JVM exit, so the cached context keeps its broker.
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @ServiceConnection
    static RabbitMQContainer rabbit = new RabbitMQContainer("rabbitmq:3.13-management");

    @BeforeAll
    static void startContainers() {
        Startables.deepStart(mysql, rabbit).join();
    }

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private RabbitTemplate rabbitTemplate;

    @Test
    void operatorReplaysAnOrdinaryQueue_andASecondFailureComesBackToTheSameRow() throws Exception {
        String id = deadLetter(PLAIN_QUEUE);

        act(id, "replay", OPERATOR, "OPERATOR", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalRequired").value(false));

        await().atMost(WAIT).until(() -> jdbc.queryForObject(
                "SELECT failure_count FROM dead_letter WHERE dead_letter_id = ? AND status IN ('OPEN', 'REPLAYED')",
                Integer.class, id) == 2);
    }

    @Test
    void anApprovalQueue_needsAnAdmin() throws Exception {
        String id = deadLetter(APPROVAL_QUEUE);

        act(id, "replay", OPERATOR, "OPERATOR", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROPOSED"));
        act(id, "decision", OPERATOR, "OPERATOR", "\"approve\":true,").andExpect(status().isForbidden());
        act(id, "decision", ADMIN, "ADMIN", "\"approve\":false,").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));

        String page = mvc.perform(as(get(MESSAGES + "?queue=" + APPROVAL_QUEUE), ADMIN, "ADMIN"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        FrozenSchemas.assertSupplementary("DeadLetterPage", JSON.readTree(page));
    }

    @Test
    void onlyOperatorAndAdmin_throughTheGateway() throws Exception {
        for (String role : new String[] {"BUYER", "SELLER", "ARBITRATOR", "INSPECTOR"}) {
            mvc.perform(as(get(MESSAGES), OPERATOR, role)).andExpect(status().isForbidden());
        }
        mvc.perform(get(MESSAGES).header("X-User-Id", OPERATOR).header("X-User-Role", "OPERATOR"))
                .andExpect(status().is4xxClientError());
        act(UUID.randomUUID().toString(), "park", ADMIN, "ADMIN", "").andExpect(status().isForbidden());
    }

    /** Sends a message no consumer accepts straight to the queue and waits until it is stored. */
    private String deadLetter(String queue) {
        String eventId = UUID.randomUUID().toString();
        String body = "{\"eventId\":\"" + eventId + "\",\"eventType\":\"off.contract\"}";
        rabbitTemplate.send("", queue, MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json").build());
        String sql = "SELECT dead_letter_id FROM dead_letter WHERE event_id = ? AND queue = ?";
        await().atMost(WAIT).until(() -> !jdbc.queryForList(sql, eventId, queue).isEmpty());
        return jdbc.queryForObject(sql, String.class, eventId, queue);
    }

    private ResultActions act(String id, String operation, String userId, String role, String extra)
            throws Exception {
        return mvc.perform(as(post(MESSAGES + "/" + id + "/" + operation), userId, role)
                .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content("{" + extra + "\"reason\":\"consumer fixed in release 12\"}"));
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String userId,
                                                    String role) {
        return request.header("X-Gateway-Secret", "test-gateway-secret").header("X-User-Id", userId)
                .header("X-User-Role", role);
    }
}
