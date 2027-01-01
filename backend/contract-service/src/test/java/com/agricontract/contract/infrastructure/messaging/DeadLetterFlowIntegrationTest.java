package com.agricontract.contract.infrastructure.messaging;

import com.agricontract.contract.infrastructure.config.RabbitMQConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.lifecycle.Startables;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DLQ replay (#258) through contract-service's own migrations, topology, consumers and security chain. The messages are
 * off the event contract, so every delivery fails; the rules themselves are tested in java-eventing.
 */
@SpringBootTest
@AutoConfigureMockMvc
class DeadLetterFlowIntegrationTest {

    private static final String MESSAGES = "/api/v1/admin/dlq/contract/messages";
    private static final String DLQ_OPERATOR = UUID.randomUUID().toString();
    private static final String DLQ_ADMIN = UUID.randomUUID().toString();
    private static final ObjectMapper JSON = new ObjectMapper();

    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42").withDatabaseName("contract_db");
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-management");

    static {
        Startables.deepStart(MYSQL, RABBIT).join();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "root"); // a migration creates triggers
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired RabbitTemplate rabbit;

    /** file.ready moves no money: an OPERATOR replays it alone. */
    @Test
    void operatorReplaysAnOrdinaryQueueAlone() throws Exception {
        String id = offContractMessage(RabbitMQConfig.FILE_READY_QUEUE);

        act(id, "replay", "OPERATOR", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalRequired").value(false));

        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.queryForObject(
                "SELECT failure_count FROM dead_letter WHERE dead_letter_id = ?", Integer.class, id) == 2);
    }

    @Test
    void aDeadLetterIsReplayedOnlyWithAnAdmin_andASecondFailureComesBackToItsRow() throws Exception {
        String id = offContractMessage(RabbitMQConfig.DEPOSIT_LOCKED_QUEUE);

        act(id, "replay", "OPERATOR", "").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PROPOSED"));
        act(id, "decision", "OPERATOR", "\"approve\":true,").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        act(id, "decision", "ADMIN", "\"approve\":true,").andExpect(status().isOk());

        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.queryForObject("SELECT failure_count FROM dead_letter"
                + " WHERE dead_letter_id = ? AND status = 'OPEN'", Integer.class, id), count -> count == 2);
        act(id, "park", "OPERATOR", "").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PARKED"));
        act(id, "park", "OPERATOR", "").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEAD_LETTER_STATE_CONFLICT"));
    }

    @Test
    void aLockedOperatorLosesTheirProposal() throws Exception {
        String id = offContractMessage(RabbitMQConfig.DEPOSIT_LOCKED_QUEUE);
        act(id, "replay", "OPERATOR", "").andExpect(jsonPath("$.status").value("PROPOSED"));

        rabbit.send("agricontract.user", "user.staff_account_changed", MessageBuilder.withBody(
                JSON.writeValueAsBytes(staffLocked(DLQ_OPERATOR)))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).build());

        await().atMost(Duration.ofSeconds(20)).until(() -> "OPEN".equals(jdbc.queryForObject(
                "SELECT status FROM dead_letter WHERE dead_letter_id = ?", String.class, id)));
    }

    @Test
    void deadLetters_onlyForStaffThroughTheGateway_andBadRequestsAre4xx() throws Exception {
        for (String role : List.of("BUYER", "SELLER", "INSPECTOR", "ARBITRATOR")) {
            mvc.perform(as(get(MESSAGES), role)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        for (String role : List.of("OPERATOR", "ADMIN")) {
            mvc.perform(as(get(MESSAGES), role)).andExpect(status().isOk());
        }
        mvc.perform(get(MESSAGES).header("X-User-Id", DLQ_OPERATOR).header("X-User-Role", "OPERATOR"))
                .andExpect(status().is4xxClientError());
        mvc.perform(as(get(MESSAGES + "?status=NOPE"), "OPERATOR")).andExpect(status().isBadRequest());
        act("not-a-uuid", "park", "OPERATOR", "").andExpect(status().isBadRequest());
        act(UUID.randomUUID().toString(), "park", "OPERATOR", "").andExpect(status().isNotFound());
    }

    /** A message no consumer accepts, straight to the queue; returns its dead letter id. */
    private String offContractMessage(String queue) {
        String eventId = UUID.randomUUID().toString();
        rabbit.send("", queue, MessageBuilder.withBody(("{\"eventId\":\"" + eventId
                + "\",\"eventType\":\"off.contract\"}").getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).build());
        return deadLetter(queue, eventId);
    }

    private String deadLetter(String queue, Object eventId) {
        String sql = "SELECT dead_letter_id FROM dead_letter WHERE queue = ? AND event_id = ?";
        await().atMost(Duration.ofSeconds(20)).until(() -> !jdbc.queryForList(sql, queue, eventId).isEmpty());
        return jdbc.queryForObject(sql, String.class, queue, eventId);
    }

    private ResultActions act(String id, String operation, String role, String extra) throws Exception {
        return mvc.perform(as(post(MESSAGES + "/" + id + "/" + operation), role)
                .header("Idempotency-Key", UUID.randomUUID()).contentType(APPLICATION_JSON)
                .content("{" + extra + "\"reason\":\"consumer fixed in release 12\"}"));
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String role) {
        return request.header("X-Gateway-Secret", "test-gateway-secret").header("X-User-Role", role)
                .header("X-User-Id", "OPERATOR".equals(role) ? DLQ_OPERATOR : DLQ_ADMIN);
    }

    private static Map<String, Object> staffLocked(String userId) {
        return Map.of("eventId", UUID.randomUUID().toString(), "eventType", "user.staff_account_changed",
                "eventVersion", 1, "occurredAt", "2026-11-29T12:00:00Z", "correlationId", UUID.randomUUID().toString(),
                "producer", "user-service", "aggregateId", userId,
                "payload", Map.of("userId", userId, "role", "OPERATOR", "action", "LOCKED", "actorUserId", DLQ_ADMIN,
                        "reason", "left the company", "occurredAt", "2026-11-29T12:00:00Z"));
    }
}
