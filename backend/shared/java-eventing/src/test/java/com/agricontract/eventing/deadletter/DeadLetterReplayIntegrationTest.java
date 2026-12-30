package com.agricontract.eventing.deadletter;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.EventingAutoConfiguration;
import com.agricontract.eventing.inbox.ProcessedEventStore;
import com.agricontract.web.error.ErrorEnvelopeExceptionHandler;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Governance §8b.1 on real MySQL and RabbitMQ, through the auto-configuration a service gets: consumer fails -> DLQ ->
 * dead_letter -> the four operations -> the same queue. "test.plain" is replayed by an OPERATOR alone, "test.money"
 * needs an ADMIN. The consumer handles a message only while {@code consumerWorks}.
 */
@Testcontainers(disabledWithoutDocker = true)
class DeadLetterReplayIntegrationTest {

    private static final String EXCHANGE = "agricontract.test";
    private static final String DLX = "agricontract.test.dlx";
    private static final String PLAIN = "test-svc.test.plain";
    private static final String MONEY = "test-svc.test.money";
    private static final String STAFF = "test-svc." + DeadLetterQueues.STAFF_ACCOUNT_CHANGED;
    private static final String GONE = "test-svc.test.gone";
    private static final Duration WAIT = Duration.ofSeconds(15);
    private static final EventEnvelopeCodec CODEC = new EventEnvelopeCodec();
    private static final UUID OPERATOR = UUID.randomUUID();
    private static final UUID ADMIN = UUID.randomUUID();
    private static final String REASON = "consumer fixed in release 12";

    @Container
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0")
            .withInitScripts("db/eventing/V1__create_eventing_tables.sql",
                    "db/eventing/V2__create_dead_letter_tables.sql");

    @Container
    static RabbitMQContainer rabbit = new RabbitMQContainer("rabbitmq:3.13-management");

    private static ConfigurableApplicationContext context;
    private static volatile boolean consumerWorks;

    @Configuration
    @EnableTransactionManagement
    @ImportAutoConfiguration({JdbcTemplateAutoConfiguration.class, RabbitAutoConfiguration.class,
            EventingAutoConfiguration.class, DeadLetterAutoConfiguration.class})
    static class Service {

        @Bean
        DataSource dataSource() {
            return new DriverManagerDataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        DeadLetterQueues deadLetterQueues() {
            return new DeadLetterQueues("test", List.of(PLAIN, MONEY, GONE, STAFF), Set.of(MONEY, STAFF), STAFF);
        }

        @Bean
        Declarables topology() {
            TopicExchange exchange = new TopicExchange(EXCHANGE);
            DirectExchange dlx = new DirectExchange(DLX);
            List<Declarable> all = new ArrayList<>(List.of(exchange, dlx));
            for (String name : List.of(PLAIN, MONEY, GONE, STAFF)) {
                String key = name.substring("test-svc.".length());
                Queue queue = QueueBuilder.durable(name).deadLetterExchange(DLX).build();
                Queue dlq = QueueBuilder.durable(name + ".dlq").build();
                all.addAll(List.of(queue, dlq, BindingBuilder.bind(queue).to(exchange).with(key),
                        BindingBuilder.bind(dlq).to(dlx).with(key), BindingBuilder.bind(dlq).to(dlx).with(name)));
            }
            return new Declarables(all);
        }

        @Bean
        Consumer consumer(JdbcTemplate jdbc, ProcessedEventStore processed, PlatformTransactionManager manager) {
            return new Consumer(jdbc, processed, new TransactionTemplate(manager));
        }
    }

    record Consumer(JdbcTemplate jdbc, ProcessedEventStore processed, TransactionTemplate transactions) {

        @RabbitListener(queues = {PLAIN, MONEY})
        public void accept(Message message) {
            if (!consumerWorks) {
                throw new IllegalStateException("consumer broken");
            }
            EventEnvelope event = CODEC.parse(message.getBody());
            transactions.executeWithoutResult(status -> {
                if (processed.markProcessed("test.consumer", event)) {
                    jdbc.update("INSERT INTO handled (event_id, body, routing_key) VALUES (?, ?, ?)",
                            event.eventId().toString(), message.getBody(),
                            message.getMessageProperties().getHeader("x-original-routing-key"));
                }
            });
        }
    }

    @RestControllerAdvice
    static class Errors extends ErrorEnvelopeExceptionHandler {
    }

    private JdbcTemplate jdbc;
    private RabbitTemplate rabbitTemplate;
    private MockMvc mvc;

    @BeforeAll
    static void start() {
        context = startService();
        context.getBean(JdbcTemplate.class).execute(
                "CREATE TABLE handled (event_id CHAR(36), body LONGBLOB, routing_key VARCHAR(255))");
    }

    private static ConfigurableApplicationContext startService(String... extra) {
        List<String> args = new ArrayList<>(List.of(
                "--spring.rabbitmq.host=" + rabbit.getHost(), "--spring.rabbitmq.port=" + rabbit.getAmqpPort(),
                "--spring.rabbitmq.publisher-confirm-type=correlated", "--spring.rabbitmq.publisher-returns=true",
                "--spring.rabbitmq.listener.simple.default-requeue-rejected=false"));
        args.addAll(List.of(extra));
        return new SpringApplicationBuilder(Service.class).web(WebApplicationType.NONE)
                .run(args.toArray(String[]::new));
    }

    @AfterAll
    static void stop() {
        if (context != null) {
            context.close();
        }
    }

    @BeforeEach
    void setUp() {
        jdbc = context.getBean(JdbcTemplate.class);
        rabbitTemplate = context.getBean(RabbitTemplate.class);
        mvc = MockMvcBuilders.standaloneSetup(context.getBean(DeadLetterController.class))
                .setControllerAdvice(new Errors()).build();
        jdbc.update("DELETE FROM dead_letter_action");
        jdbc.update("DELETE FROM dead_letter");
        consumerWorks = false;
    }

    // ---- replay ----

    @Test
    void operatorReplaysAPlainQueue_sameBytes_handledOnce() throws Exception {
        EventEnvelope event = event("test.plain", Map.of("n", 1));
        String id = dead("test.plain", PLAIN, event);
        consumerWorks = true;

        act("replay", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REPLAYED"))
                .andExpect(jsonPath("$.approvalRequired").value(false))
                .andExpect(jsonPath("$.eventId").value(event.eventId().toString()))
                .andExpect(jsonPath("$.originalRoutingKey").value("test.plain"))
                .andExpect(jsonPath("$.lastReason").value(REASON));

        await().atMost(WAIT).until(() -> handled(event) == 1);
        Map<String, Object> row = jdbc.queryForMap("SELECT body, routing_key FROM handled WHERE event_id = ?",
                event.eventId().toString());
        assertThat((byte[]) row.get("body")).isEqualTo(CODEC.toJson(event).getBytes(StandardCharsets.UTF_8));
        assertThat(row.get("routing_key")).isEqualTo("test.plain");
        assertThat(trail(id)).containsExactly("REPLAYED " + event.eventId() + " " + OPERATOR + " OPERATOR " + REASON);
    }

    @Test
    void anEventAlreadyProcessed_isSkippedWhenReplayed() throws Exception {
        EventEnvelope event = event("test.plain", Map.of());
        String id = dead("test.plain", PLAIN, event);
        consumerWorks = true;
        send("test.plain", event); // processed meanwhile by another way
        await().atMost(WAIT).until(() -> handled(event) == 1);

        act("replay", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isOk());

        await().during(Duration.ofSeconds(1)).atMost(WAIT).until(() -> handled(event) == 1);
        assertThat(statusOf(id)).isEqualTo("REPLAYED");
    }

    @Test
    void aReplayedMessageThatFailsAgain_reopensTheSameRow() throws Exception {
        EventEnvelope event = event("test.plain", Map.of());
        String id = dead("test.plain", PLAIN, event);

        act("replay", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isOk());

        await().atMost(WAIT).until(() -> failures(id) == 2);
        assertThat(jdbc.queryForMap("SELECT status, original_routing_key FROM dead_letter WHERE dead_letter_id = ?",
                id)).containsEntry("status", "OPEN").containsEntry("original_routing_key", "test.plain");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dead_letter", Integer.class)).isEqualTo(1);
        assertThat(trail(id)).hasSize(2).last().asString().startsWith("FAILED_AGAIN " + event.eventId());
    }

    @Test
    void theBrokerCannotDeliver_503AndNothingChanged() throws Exception {
        EventEnvelope event = event("test.gone", Map.of());
        rabbitTemplate.send("", GONE + ".dlq", message(event));
        String id = awaitLetter(GONE, event);
        context.getBean(AmqpAdmin.class).deleteQueue(GONE);

        act("replay", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

        assertThat(statusOf(id)).isEqualTo("OPEN");
        assertThat(trail(id)).isEmpty();
    }

    // ---- approval ----

    @Test
    void aMoneyQueue_isProposed_andSentOnlyByAnotherAdmin() throws Exception {
        EventEnvelope event = event("test.money", Map.of());
        String id = dead("test.money", MONEY, event);
        consumerWorks = true;

        act("replay", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROPOSED"))
                .andExpect(jsonPath("$.approvalRequired").value(true))
                .andExpect(jsonPath("$.proposedBy").value(OPERATOR.toString()))
                .andExpect(jsonPath("$.proposedAt").isNotEmpty());
        // the same person holding ADMIN too
        act("decision", id, OPERATOR, "ADMIN", decision(true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SAME_ACTOR"));
        assertThat(handled(event)).isZero();

        act("decision", id, ADMIN, "ADMIN", decision(true)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REPLAYED"))
                .andExpect(jsonPath("$.proposedBy").isEmpty());

        await().atMost(WAIT).until(() -> handled(event) == 1);
        assertThat(trail(id)).extracting(line -> line.split(" ")[0]).containsExactly("PROPOSED", "APPROVED");
        assertThat(trail(id).get(1)).contains(ADMIN + " ADMIN");
    }

    @Test
    void aRefusedProposal_goesBackToOpen_andNothingIsSent() throws Exception {
        EventEnvelope event = event("test.money", Map.of());
        String id = dead("test.money", MONEY, event);
        consumerWorks = true;
        act("replay", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isOk());

        act("decision", id, ADMIN, "ADMIN", decision(false)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));

        assertThat(handled(event)).isZero();
        assertThat(trail(id)).last().asString().startsWith("REFUSED");
    }

    @Test
    void lockingTheProposer_cancelsOnlyTheirProposals_andARepeatedEventDoesNothing() throws Exception {
        String mine = dead("test.money", MONEY, event("test.money", Map.of()));
        String other = dead("test.money", MONEY, event("test.money", Map.of()));
        act("replay", mine, OPERATOR, "OPERATOR", reason()).andExpect(status().isOk());
        act("replay", other, UUID.randomUUID(), "OPERATOR", reason()).andExpect(status().isOk());

        EventEnvelope unlocked = staff("UNLOCKED");
        send(DeadLetterQueues.STAFF_ACCOUNT_CHANGED, unlocked);
        EventEnvelope locked = staff("LOCKED");
        send(DeadLetterQueues.STAFF_ACCOUNT_CHANGED, locked);

        await().atMost(WAIT).until(() -> "OPEN".equals(statusOf(mine)));
        assertThat(statusOf(other)).isEqualTo("PROPOSED");
        assertThat(trail(mine)).last().asString().startsWith("CANCELLED").contains(locked.eventId().toString());

        // unlocked since and proposed again: the old event replayed must not cancel the new proposal
        act("replay", mine, OPERATOR, "OPERATOR", reason()).andExpect(status().isOk());
        send(DeadLetterQueues.STAFF_ACCOUNT_CHANGED, locked);
        await().during(Duration.ofSeconds(1)).atMost(WAIT).until(() -> "PROPOSED".equals(statusOf(mine)));
    }

    @Test
    void withTheSharedListenerOff_nothingConsumesTheStaffQueue() throws Exception {
        // a virtual host of its own: the other context listens on the same queue names
        for (List<String> command : List.of(List.of("rabbitmqctl", "add_vhost", "own-consumer"),
                List.of("rabbitmqctl", "set_permissions", "-p", "own-consumer", rabbit.getAdminUsername(),
                        ".*", ".*", ".*"))) {
            assertThat(rabbit.execInContainer(command.toArray(String[]::new)).getExitCode()).isZero();
        }
        try (ConfigurableApplicationContext service = startService("--spring.rabbitmq.virtual-host=own-consumer",
                "--" + DeadLetterAutoConfiguration.STAFF_LISTENER_PROPERTY + "=false")) {
            AmqpAdmin admin = service.getBean(AmqpAdmin.class);
            // the rest of the package runs
            await().atMost(WAIT).until(() -> admin.getQueueInfo(PLAIN).getConsumerCount() == 1
                    && admin.getQueueInfo(STAFF + ".dlq").getConsumerCount() == 1);

            service.getBean(RabbitTemplate.class).send(EXCHANGE, DeadLetterQueues.STAFF_ACCOUNT_CHANGED,
                    message(staff("LOCKED")));

            await().during(Duration.ofSeconds(1)).atMost(WAIT).until(() ->
                    admin.getQueueInfo(STAFF).getConsumerCount() == 0
                            && admin.getQueueInfo(STAFF).getMessageCount() == 1);
        }
    }

    @Test
    void aServicesOwnConsumer_cancelsOnlyThatUsersProposals_inItsOwnTransaction() throws Exception {
        String mine = dead("test.money", MONEY, event("test.money", Map.of()));
        String other = dead("test.money", MONEY, event("test.money", Map.of()));
        act("replay", mine, OPERATOR, "OPERATOR", reason()).andExpect(status().isOk());
        act("replay", other, UUID.randomUUID(), "OPERATOR", reason()).andExpect(status().isOk());
        DeadLetters deadLetters = context.getBean(DeadLetters.class);
        TransactionTemplate caller = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        ProcessedEventStore processed = context.getBean(ProcessedEventStore.class);
        EventEnvelope lock = staff("LOCKED");
        String locked = OPERATOR.toString().toUpperCase();

        assertThatThrownBy(() -> deadLetters.cancelProposalsOf(locked, lock.eventId()))
                .isInstanceOf(IllegalStateException.class);
        caller.executeWithoutResult(status -> {
            deadLetters.cancelProposalsOf(locked, lock.eventId());
            status.setRollbackOnly();
        });
        assertThat(statusOf(mine)).isEqualTo("PROPOSED");

        caller.executeWithoutResult(status -> {
            assertThat(processed.markProcessed("test.staff", lock)).isTrue();
            deadLetters.cancelProposalsOf(locked, lock.eventId());
        });

        assertThat(statusOf(mine)).isEqualTo("OPEN");
        assertThat(statusOf(other)).isEqualTo("PROPOSED");
        assertThat(trail(mine)).last().asString().startsWith("CANCELLED").contains(lock.eventId().toString());
        // only the caller's claim: the package did not claim the event under its own name
        assertThat(jdbc.queryForList("SELECT consumer_name FROM processed_event WHERE event_id = ?", String.class,
                lock.eventId().toString())).containsExactly("test.staff");
    }

    @Test
    void aStaffEventOffTheContract_isADeadLetterThatNeedsApproval() {
        EventEnvelope event = event(DeadLetterQueues.STAFF_ACCOUNT_CHANGED, Map.of("userId", "x"));
        send(DeadLetterQueues.STAFF_ACCOUNT_CHANGED, event);

        String id = awaitLetter(STAFF, event);
        assertThat(context.getBean(DeadLetters.class).page(null, STAFF, 0, 20).content())
                .singleElement().satisfies(letter -> {
                    assertThat(letter.deadLetterId()).isEqualTo(id);
                    assertThat(letter.approvalRequired()).isTrue();
                });
    }

    // ---- park and wrong states ----

    @Test
    void aParkedMessage_isKept_andCanStillBeReplayed() throws Exception {
        EventEnvelope event = event("test.plain", Map.of());
        String id = dead("test.plain", PLAIN, event);

        act("park", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARKED"));
        act("park", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEAD_LETTER_STATE_CONFLICT"));
        assertThat(jdbc.queryForObject("SELECT LENGTH(body) FROM dead_letter WHERE dead_letter_id = ?",
                Integer.class, id)).isPositive();

        consumerWorks = true;
        act("replay", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isOk());
        await().atMost(WAIT).until(() -> handled(event) == 1);
        assertThat(trail(id)).extracting(line -> line.split(" ")[0]).containsExactly("PARKED", "REPLAYED");
    }

    @Test
    void aBrokenEnvelope_canOnlyBeParked() throws Exception {
        rabbitTemplate.send("", PLAIN, MessageBuilder.withBody("broken".getBytes(StandardCharsets.UTF_8)).build());
        await().atMost(WAIT).until(() -> context.getBean(DeadLetters.class).countWaiting() == 1);
        String id = jdbc.queryForObject("SELECT dead_letter_id FROM dead_letter", String.class);

        act("replay", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEAD_LETTER_STATE_CONFLICT"));
        act("park", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId").isEmpty());
        assertThat(context.getBean(DeadLetters.class).countWaiting()).isZero();
    }

    @Test
    void wrongStates_andAnUnknownId() throws Exception {
        String id = dead("test.money", MONEY, event("test.money", Map.of()));

        act("decision", id, ADMIN, "ADMIN", decision(true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEAD_LETTER_STATE_CONFLICT"));
        act("replay", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isOk());
        act("replay", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isConflict());
        act("park", id, OPERATOR, "OPERATOR", reason()).andExpect(status().isConflict());
        act("park", UUID.randomUUID().toString(), OPERATOR, "OPERATOR", reason()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void theSameIdempotencyKey_actsOnce_andIsAConflictForAnotherRequest() throws Exception {
        String id = dead("test.money", MONEY, event("test.money", Map.of()));
        UUID key = UUID.randomUUID();

        act("replay", id, OPERATOR, "OPERATOR", reason(), key).andExpect(status().isOk());
        act("replay", id, OPERATOR, "OPERATOR", reason(), key).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROPOSED"));
        act("park", id, OPERATOR, "OPERATOR", reason(), key).andExpect(status().isConflict());

        assertThat(trail(id)).hasSize(1);
    }

    // ---- HTTP ----

    @Test
    void theList_filtersPagesAndNeverShowsThePayload() throws Exception {
        String plain = dead("test.plain", PLAIN, event("test.plain", Map.of("email", "private@example.com")));
        String money = dead("test.money", MONEY, event("test.money", Map.of()));
        act("park", plain, OPERATOR, "OPERATOR", reason()).andExpect(status().isOk());

        list("").andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].deadLetterId", containsInAnyOrder(plain, money)))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content[0].body").doesNotExist())
                .andExpect(jsonPath("$.content[0].properties").doesNotExist())
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("private@example.com"))));
        list("?status=PARKED").andExpect(jsonPath("$.content[*].deadLetterId", contains(plain)));
        list("?queue=" + MONEY).andExpect(jsonPath("$.content[*].deadLetterId", contains(money)));
        list("?size=1&page=1").andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
        for (String bad : List.of("?status=GONE", "?size=0", "?size=101", "?page=-1", "?queue=" + "q".repeat(201))) {
            list(bad).andExpect(status().isBadRequest());
        }
    }

    @Test
    void eachOperationHasItsOwnRole_noFallback() throws Exception {
        String id = UUID.randomUUID().toString();
        act("replay", id, ADMIN, "ADMIN", reason()).andExpect(status().isForbidden());
        act("park", id, ADMIN, "ADMIN", reason()).andExpect(status().isForbidden());
        act("decision", id, OPERATOR, "OPERATOR", decision(true)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/dlq/test/messages").with(as(ADMIN, "ADMIN"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/dlq/test/messages").with(as(ADMIN, "ARBITRATOR")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/dlq/escrow/messages").with(as(ADMIN, "ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void badBodiesAndHeaders_are400() throws Exception {
        String id = UUID.randomUUID().toString();
        for (String body : List.of("", "[]", "null", "{}", "{\"reason\":\"too short\"}", "{\"reason\":1234567890123}",
                "{\"reason\":\"" + "r".repeat(501) + "\"}", "{\"reason\":\"" + REASON + "\",\"approve\":true}")) {
            act("replay", id, OPERATOR, "OPERATOR", body).andExpect(status().isBadRequest());
        }
        act("decision", id, ADMIN, "ADMIN", "{\"approve\":\"true\",\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isBadRequest());
        act("replay", "not-a-uuid", OPERATOR, "OPERATOR", reason()).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/admin/dlq/test/messages/" + id + "/replay").with(as(OPERATOR, "OPERATOR"))
                .contentType(MediaType.APPLICATION_JSON).content(reason())).andExpect(status().isBadRequest());
    }

    // ---- helpers ----

    private static String reason() {
        return "{\"reason\":\"" + REASON + "\"}";
    }

    private static String decision(boolean approve) {
        return "{\"approve\":" + approve + ",\"reason\":\"" + REASON + "\"}";
    }

    private ResultActions list(String query) throws Exception {
        return mvc.perform(get("/api/v1/admin/dlq/test/messages" + query).with(as(OPERATOR, "OPERATOR")));
    }

    private ResultActions act(String operation, String id, UUID actor, String role, String body) throws Exception {
        return act(operation, id, actor, role, body, UUID.randomUUID());
    }

    private ResultActions act(String operation, String id, UUID actor, String role, String body, UUID key)
            throws Exception {
        return mvc.perform(post("/api/v1/admin/dlq/test/messages/" + id + "/" + operation).with(as(actor, role))
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static RequestPostProcessor as(UUID userId, String role) {
        return request -> {
            request.setUserPrincipal(userId::toString);
            request.addUserRole(role);
            return request;
        };
    }

    private static EventEnvelope event(String type, Map<String, Object> payload) {
        return new EventEnvelope(UUID.randomUUID(), type, 1, Instant.parse("2026-12-30T03:00:00Z"), "user-service",
                "a-1", "corr-1", null, null, payload);
    }

    private static EventEnvelope staff(String action) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userId", OPERATOR.toString().toUpperCase());
        payload.put("role", "OPERATOR");
        payload.put("action", action);
        payload.put("actorUserId", ADMIN.toString());
        payload.put("reason", "left the company");
        payload.put("occurredAt", "2026-12-30T03:00:00Z");
        return event(DeadLetterQueues.STAFF_ACCOUNT_CHANGED, payload);
    }

    private static Message message(EventEnvelope event) {
        return MessageBuilder.withBody(CODEC.toJson(event).getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json").setMessageId(event.eventId().toString()).build();
    }

    private void send(String routingKey, EventEnvelope event) {
        rabbitTemplate.send(EXCHANGE, routingKey, message(event));
    }

    /** Publishes while the consumer is broken and returns the id of the resulting dead letter. */
    private String dead(String routingKey, String queue, EventEnvelope event) {
        send(routingKey, event);
        return awaitLetter(queue, event);
    }

    private String awaitLetter(String queue, EventEnvelope event) {
        String sql = "SELECT dead_letter_id FROM dead_letter WHERE queue = ? AND event_id = ?";
        await().atMost(WAIT).until(() -> !jdbc.queryForList(sql, queue, event.eventId().toString()).isEmpty());
        return jdbc.queryForObject(sql, String.class, queue, event.eventId().toString());
    }

    private int handled(EventEnvelope event) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM handled WHERE event_id = ?", Integer.class,
                event.eventId().toString());
    }

    private String statusOf(String id) {
        return jdbc.queryForObject("SELECT status FROM dead_letter WHERE dead_letter_id = ?", String.class, id);
    }

    private int failures(String id) {
        return jdbc.queryForObject("SELECT failure_count FROM dead_letter WHERE dead_letter_id = ?", Integer.class,
                id);
    }

    private List<String> trail(String id) {
        return jdbc.query("SELECT * FROM dead_letter_action WHERE dead_letter_id = ? ORDER BY id",
                (rs, row) -> String.join(" ", rs.getString("action"), rs.getString("event_id"),
                        rs.getString("actor_id"), rs.getString("actor_role"), rs.getString("reason")), id);
    }
}
