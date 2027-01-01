package com.agricontract.audit.infrastructure.messaging;

import java.nio.charset.StandardCharsets;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.MockMvc;
import com.agricontract.eventing.deadletter.DeadLetterController;
import com.agricontract.audit.infrastructure.config.RabbitConfiguration;
import com.agricontract.audit.application.dto.AuditIngestCommand;
import com.agricontract.audit.application.usecase.IngestAuditEventUseCase;
import com.agricontract.audit.domain.model.SubjectType;
import com.agricontract.audit.application.dto.AdminRecordsQuery;
import com.agricontract.audit.domain.model.StoredAuditRecord;
import com.agricontract.audit.infrastructure.contract.FrozenSchemas;
import com.agricontract.audit.infrastructure.web.AuditExceptionHandler;
import com.agricontract.audit.infrastructure.web.AuditHashController;
import com.agricontract.audit.infrastructure.web.GatewayIdentityFilter;
import com.agricontract.audit.infrastructure.web.InternalAuditRecordsController;
import com.agricontract.audit.infrastructure.web.InternalSecretFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.agricontract.audit.infrastructure.TestSigningKeystore;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole service on real MySQL (production migration and grants) and RabbitMQ. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ContractSignedFlowIntegrationTest {

    static final String UTC = "?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true";
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42")
            .withDatabaseName("audit_db").withUsername("audit_migration")
            .withPassword("test-only-migration-password").withEnv("MYSQL_ROOT_HOST", "%");
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-management");
    static final ObjectMapper JSON = new ObjectMapper();
    private static final String MESSAGES = "/api/v1/admin/dlq/audit/messages";
    private static final String DLQ_OPERATOR = UUID.randomUUID().toString();
    private static final String DLQ_ADMIN = UUID.randomUUID().toString();

    static {
        MYSQL.start();
        RABBIT.start();
        try {
            // Production order: Flyway as the migration account, then ops/grants.sql for the runtime account.
            Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                    .locations("classpath:db/migration").load().migrate();
            JdbcTemplate admin = new JdbcTemplate(
                    new DriverManagerDataSource(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword()));
            admin.execute("CREATE USER 'audit_runtime'@'%' IDENTIFIED BY 'test-only-runtime-password'");
            String sql = Files.readString(Path.of("ops/grants.sql")).replaceAll("(?m)--[^\\r\\n]*", "");
            for (String statement : sql.split(";")) {
                if (!statement.isBlank()) admin.execute(statement);
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> MYSQL.getJdbcUrl() + UTC);
        registry.add("spring.datasource.username", () -> "audit_runtime");
        registry.add("spring.datasource.password", () -> "test-only-runtime-password");
        registry.add("spring.flyway.url", () -> MYSQL.getJdbcUrl());
        registry.add("spring.flyway.user", MYSQL::getUsername);
        registry.add("spring.flyway.password", MYSQL::getPassword);
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
        registry.add("audit.dlq-monitor.enabled", () -> "false");
        registry.add("agricontract.eventing.outbox.enabled", () -> "false");
        registry.add("audit.verify.cron", () -> "-");
        registry.add("audit.verify.admin-emails", () -> "admin@example.com");
        registry.add("audit.verify.software-buyer-emails", () -> "buyer1@example.com,buyer2@example.com");
        registry.add("gateway.internal-secret", () -> "test-only-gateway-secret");
        registry.add("audit.external-verifier.api-key", () -> "test-only-verifier-key");
        registry.add("service.internal-secret", () -> "test-only-service-secret");
        registry.add("document-signing.keystore-path", SIGNING_KEYSTORE::toString);
        registry.add("document-signing.keystore-password", () -> TestSigningKeystore.PASSWORD);
    }

    static final java.nio.file.Path SIGNING_KEYSTORE = TestSigningKeystore.create();

    @Autowired RabbitTemplate rabbit;
    @Autowired com.agricontract.pdfsigning.DocumentSigningKey signingKey;
    @Autowired com.agricontract.audit.application.usecase.VerifyAuditChainUseCase verifyAuditChain;
    @Autowired com.agricontract.audit.domain.repository.AuditRecordRepository auditRecords;
    @Autowired com.agricontract.audit.application.port.TransactionRunner transactionRunner;
    @Autowired com.agricontract.audit.application.port.AuditNotificationPublisher auditNotifications;
    @Autowired AmqpAdmin admin;
    @Autowired VerifyChainJob verifyChainJob;
    @Autowired IngestAuditEventUseCase ingest;
    @Autowired AuditHashController hashController;
    @Autowired GatewayIdentityFilter gatewayIdentityFilter;
    @Autowired InternalAuditRecordsController internalAuditRecordsController;
    @Autowired InternalSecretFilter internalSecretFilter;
    @Autowired JdbcTemplate jdbc;
    @Autowired DeadLetterController deadLetterController;
    @Autowired com.agricontract.audit.application.usecase.ReadAuditTrailUseCase trails;

    static JdbcTemplate root() {
        return new JdbcTemplate(new DriverManagerDataSource(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword()));
    }

    @Test
    void intactChainEnqueuesOnlyADigestForSoftwareBuyers() throws Exception {
        root().update("DELETE FROM event_outbox");
        signedContractWithEvents();
        String head = jdbc.queryForObject("SELECT record_hash FROM audit_record ORDER BY global_seq DESC LIMIT 1",
                String.class);

        verifyChainJob.verify();

        JsonNode command = onlyAuditCommand("notification.audit_digest_requested");
        assertThat(command.at("/payload/recordHash").asText()).isEqualTo(head);
        assertThat(command.at("/payload/recipients")).isEqualTo(JSON.readTree("""
                [{"userId":null,"email":"buyer1@example.com","role":"SOFTWARE_BUYER"},
                 {"userId":null,"email":"buyer2@example.com","role":"SOFTWARE_BUYER"}]
                """));
    }

    /** D154: start-up registered the configured PDF signing certificate in the chain, as a SYSTEM record. */
    @Test
    void startUpRegisteredTheSigningCertificateOnce() throws Exception {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT subject_type, subject_id, source_event_id,"
                + " source_hash, content FROM audit_record WHERE source_type = 'DOCUMENT_SIGNING_KEY_REGISTERED'");

        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst()).containsEntry("subject_type", "SYSTEM").containsEntry("subject_id", "SYSTEM")
                .containsEntry("source_hash", signingKey.fingerprintHex());
        JsonNode content = JSON.readTree((String) rows.getFirst().get("content"));
        assertThat(content.get("fingerprint").asText()).isEqualTo(signingKey.fingerprint());
        assertThat(content.get("subjectDn").asText()).isEqualTo(signingKey.subjectDn());
        assertThat(content.has("privateKey")).isFalse();
    }

    @Test
    void tamperedChainEnqueuesOnlyOneAlertForAdminAndAllSoftwareBuyers() throws Exception {
        root().update("DELETE FROM event_outbox");
        String contractId = (String) signedContractWithEvents().get("contractId");
        String target = jdbc.queryForObject("SELECT record_id FROM audit_record WHERE subject_id = ?"
                + " ORDER BY global_seq LIMIT 1", String.class, contractId);
        String original = jdbc.queryForObject("SELECT content FROM audit_record WHERE record_id = ?", String.class,
                target);
        root().update("UPDATE audit_record SET content = JSON_SET(content, '$.testValue', 'tampered')"
                + " WHERE record_id = ?", target);
        try {
            verifyChainJob.verify();

            JsonNode command = onlyAuditCommand("notification.audit_failure_requested");
            assertThat(command.at("/payload/failureSummary/recordId").asText()).isEqualTo(target);
            assertThat(command.at("/payload/failureSummary/reason").asText()).isEqualTo("HASH_MISMATCH");
            assertThat(command.at("/payload/recipients")).isEqualTo(JSON.readTree("""
                    [{"userId":null,"email":"admin@example.com","role":"ADMIN"},
                     {"userId":null,"email":"buyer1@example.com","role":"SOFTWARE_BUYER"},
                     {"userId":null,"email":"buyer2@example.com","role":"SOFTWARE_BUYER"}]
                    """));
        } finally {
            root().update("UPDATE audit_record SET content = ? WHERE record_id = ?", original, target);
        }
    }

    /** D154: a swapped key file is caught by the weekly check: one frozen-schema alert, no digest. */
    @Test
    void anotherSigningKeyEnqueuesOnlyOneAlertAndNoDigest() throws Exception {
        root().update("DELETE FROM event_outbox");
        String registeredId = jdbc.queryForObject("SELECT record_id FROM audit_record"
                + " WHERE source_type = 'DOCUMENT_SIGNING_KEY_REGISTERED'", String.class);
        var swapped = com.agricontract.pdfsigning.DocumentSigningKey.load(TestSigningKeystore.create().toString(),
                TestSigningKeystore.PASSWORD);
        var check = new com.agricontract.audit.application.usecase.RunScheduledChainVerificationUseCase(
                verifyAuditChain, auditRecords, transactionRunner, auditNotifications,
                new com.agricontract.audit.application.dto.DocumentSigningCertificate(swapped.fingerprint(),
                        swapped.fingerprintHex(), swapped.subjectDn(), swapped.notBefore(), swapped.notAfter(),
                        "-----BEGIN CERTIFICATE-----\nswapped\n-----END CERTIFICATE-----\n"));

        check.execute();

        JsonNode command = onlyAuditCommand("notification.audit_failure_requested");
        assertThat(command.at("/payload/failureSummary")).isEqualTo(JSON.valueToTree(Map.of(
                "reason", "DOCUMENT_SIGNING_KEY_MISMATCH", "recordId", registeredId,
                "registeredFingerprint", signingKey.fingerprint(), "configuredFingerprint", swapped.fingerprint())));
        assertThat(command.at("/payload/recipients")).hasSize(3);
    }

    private JsonNode onlyAuditCommand(String eventType) throws Exception {
        List<String> envelopes = jdbc.queryForList("SELECT envelope FROM event_outbox", String.class);
        assertThat(envelopes).hasSize(1);
        JsonNode command = JSON.readTree(envelopes.getFirst());
        assertThat(command.path("eventType").asText()).isEqualTo(eventType);
        FrozenSchemas.assertNotification(command);
        return command;
    }

    @Test
    void verifierKeyIsRequiredAndReturnsTheContractsLatestHash() throws Exception {
        String contractId = UUID.randomUUID().toString();
        ingestTestRecord(contractId, "MILESTONE_EVENT", "milestone.seller_weighed", Map.of("contractId", contractId));
        String headEvent = ingestTestRecord(contractId, "MILESTONE_EVENT", "milestone.buyer_received",
                Map.of("contractId", contractId));
        ingestTestRecord(UUID.randomUUID().toString(), "MILESTONE_EVENT", "milestone.seller_weighed", Map.of("test", "decoy"));
        String expected = jdbc.queryForObject("SELECT record_hash FROM audit_record WHERE source_event_id = ?",
                String.class, headEvent);

        var mvc = MockMvcBuilders.standaloneSetup(hashController).setControllerAdvice(new AuditExceptionHandler())
                .addFilters(gatewayIdentityFilter).build();
        var path = "/api/v1/security/audit-hash";
        mvc.perform(get(path).param("contractId", contractId).header("X-Gateway-Secret", "test-only-gateway-secret"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get(path).param("contractId", contractId).header("X-Api-Key", "test-only-gateway-secret"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        var response = mvc.perform(get(path).param("contractId", contractId).header("X-Api-Key", "test-only-verifier-key"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.contractId").value(contractId))
                .andExpect(jsonPath("$.recordHash").value(expected)).andReturn().getResponse();
        FrozenSchemas.assertApiSchema("AuditHashResponse", JSON.readTree(response.getContentAsString()));
        mvc.perform(get(path).param("contractId", UUID.randomUUID().toString())
                        .header("X-Api-Key", "test-only-verifier-key"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("AUDIT_TRAIL_NOT_FOUND"));
    }

    @Test
    void internalRecordsRequireServiceSecretAndProjectOnlyTheMatchingRecords() throws Exception {
        String contractId = UUID.randomUUID().toString();
        String milestoneId = UUID.randomUUID().toString();
        String decisionId = UUID.randomUUID().toString();
        ingestTestRecord(contractId, "CONTRACT_SIGNED", "contract.signed", Map.of("contractId", contractId));
        String settlement = ingestTestRecord(contractId, "MILESTONE_EVENT", "milestone.settled",
                Map.of("contractId", contractId, "milestoneId", milestoneId, "lockedAmount", "150.00",
                        "actualAmount", "100.00"));
        String penalty = ingestTestRecord(contractId, "MILESTONE_EVENT", "milestone.cancelled_with_penalty",
                Map.of("contractId", contractId, "milestoneId", milestoneId, "remedyDecisionId", decisionId,
                        "penaltyAmount", "25.00"));
        ingestTestRecord(UUID.randomUUID().toString(), "MILESTONE_EVENT", "milestone.seller_weighed",
                Map.of("milestoneId", milestoneId));

        var mvc = MockMvcBuilders.standaloneSetup(internalAuditRecordsController)
                .setControllerAdvice(new AuditExceptionHandler()).addFilters(gatewayIdentityFilter, internalSecretFilter)
                .build();
        String path = "/internal/v1/audit/records";
        mvc.perform(get(path).param("contractId", contractId).header("X-Gateway-Secret", "test-only-gateway-secret"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get(path).param("contractId", contractId).header("X-Internal-Secret", "test-only-gateway-secret"))
                .andExpect(status().isUnauthorized());

        var response = mvc.perform(get(path).param("contractId", contractId).param("sourceType", "MILESTONE_EVENT")
                        .header("X-Internal-Secret", "test-only-service-secret"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].sourceEventId").value(settlement))
                .andExpect(jsonPath("$[0].content.settledAmount").value("100.00"))
                .andExpect(jsonPath("$[0].content.releaseLegs[0].amount").value("100.00"))
                .andExpect(jsonPath("$[0].content.refundLegs[0].amount").value("50.00"))
                .andExpect(jsonPath("$[1].sourceEventId").value(penalty))
                .andExpect(jsonPath("$[1].content.seizedAmount").value("25.00"))
                .andExpect(jsonPath("$[1].content.releaseLegs[0].remedyDecisionId").value(decisionId))
                .andReturn().getResponse();
        JsonNode records = JSON.readTree(response.getContentAsString());
        FrozenSchemas.assertApiSchema("AuditRecordList", records);
        Instant firstCreated = Instant.parse(records.get(0).path("createdAt").asText());
        String from = firstCreated.minusSeconds(1).toString();
        mvc.perform(get(path).param("contractId", contractId).param("sourceType", "MILESTONE_EVENT")
                        .param("from", from).param("to", firstCreated.toString())
                        .header("X-Internal-Secret", "test-only-service-secret"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(path).param("contractId", contractId).param("from", from)
                        .header("X-Internal-Secret", "test-only-service-secret"))
                .andExpect(status().isBadRequest());

        // #1068: the contracts the reconciliation starts from.
        String listPath = "/internal/v1/audit/contract-ids";
        String to = Instant.parse(records.get(1).path("createdAt").asText()).plusSeconds(1).toString();
        String listed = mvc.perform(get(listPath).param("sourceType", "MILESTONE_EVENT").param("from", from)
                        .param("to", to).header("X-Internal-Secret", "test-only-service-secret"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        FrozenSchemas.assertApiSchema("AuditedContractIds", JSON.readTree(listed));
        assertThat(JSON.readTree(listed)).filteredOn(id -> contractId.equals(id.asText())).hasSize(1);
        mvc.perform(get(listPath).param("sourceType", "NO_SUCH_SOURCE").param("from", from).param("to", to)
                        .header("X-Internal-Secret", "test-only-service-secret"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(listPath).param("sourceType", "MILESTONE_EVENT").param("from", to).param("to", from)
                        .header("X-Internal-Secret", "test-only-service-secret"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(listPath).param("sourceType", "MILESTONE_EVENT").param("from", from)
                        .header("X-Internal-Secret", "test-only-service-secret"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(listPath).param("sourceType", "MILESTONE_EVENT").param("from", from).param("to", to))
                .andExpect(status().isUnauthorized());
    }

    private String ingestTestRecord(String contractId, String sourceType, String eventType, Map<String, Object> content) {
        String eventId = UUID.randomUUID().toString();
        ingest.execute(new AuditIngestCommand(SubjectType.CONTRACT, contractId, sourceType, eventType, eventId,
                null, null, null, Instant.now(), content));
        return eventId;
    }

    // ---- D97: the evidence log ----

    /** contract.signed then two milestone events of the same contract, all chained; returns the signed payload. */
    private Map<String, Object> signedContractWithEvents() throws Exception {
        Map<String, Object> signed = ContractSignedConsumerTest.validEvent();
        Map<String, Object> signedPayload = ContractSignedConsumerTest.payload(signed);
        String contractId = (String) signedPayload.get("contractId");
        send(signed);
        // Each queue has its own listener, so events of different types are chained in no guaranteed order.
        awaitRows(contractId, 1);
        Map<String, Map<String, Object>> samples = CatalogEventConsumerTest.samples();
        for (String type : List.of("milestone.seller_weighed", "milestone.buyer_received")) {
            Map<String, Object> payload = samples.get(type);
            payload.put("contractId", contractId);
            sendTo(CatalogEvent.CONTRACTS, CatalogEventConsumerTest.envelope(type, payload));
        }
        awaitRows(contractId, 3);
        return signedPayload;
    }

    @Test
    void aParty_readsItsContractsChain_strangersAndUnknownContractsGet404() throws Exception {
        Map<String, Object> signed = signedContractWithEvents();
        String contractId = (String) signed.get("contractId");

        var view = trails.forParty(contractId, (String) signed.get("buyerId"));
        assertThat(view.records()).hasSize(3);
        assertThat(view.records().getFirst().record().sourceType()).isEqualTo("CONTRACT_SIGNED");
        assertThat(view.currentRecordHash()).isEqualTo(view.records().getLast().recordHash());
        assertThat(trails.forParty(contractId, (String) signed.get("sellerId")).records()).hasSize(3);
        assertThat(trails.verifyForParty(contractId, (String) signed.get("sellerId")).valid()).isTrue();

        assertThatThrownBy(() -> trails.forParty(contractId, java.util.UUID.randomUUID().toString()))
                .isInstanceOf(com.agricontract.audit.application.exception.AuditTrailNotFoundException.class);
        assertThatThrownBy(() -> trails.forParty(java.util.UUID.randomUUID().toString(),
                (String) signed.get("buyerId")))
                .isInstanceOf(com.agricontract.audit.application.exception.AuditTrailNotFoundException.class);
        assertThat(count("source_type", "AUDIT_VIEWED")).as("a party's read is not chained").isZero();
    }

    @Test
    void anAdminRead_isChainedAsSystem_andNeverJoinsTheContractsChain() throws Exception {
        Map<String, Object> signed = signedContractWithEvents();
        String contractId = (String) signed.get("contractId");
        String admin = java.util.UUID.randomUUID().toString();
        int before = count("source_type", "AUDIT_VIEWED");

        var view = trails.forAdmin(contractId, admin);
        var page = trails.globalForAdmin(AdminRecordsQuery.none(), 0, 5, admin);

        assertThat(view.records()).hasSize(3);
        assertThat(count("source_type", "AUDIT_VIEWED")).isEqualTo(before + 2);
        Map<String, Object> viewed = jdbc.queryForMap("SELECT subject_type, subject_id, content FROM audit_record"
                + " WHERE source_type = 'AUDIT_VIEWED' AND JSON_UNQUOTE(JSON_EXTRACT(content, '$.contractId')) = ?",
                contractId);
        assertThat(viewed).containsEntry("subject_type", "SYSTEM").containsEntry("subject_id", "SYSTEM");
        assertThat((String) viewed.get("content")).contains(admin);
        assertThat(trails.forParty(contractId, (String) signed.get("buyerId")).records()).hasSize(3);
        assertThat(page.records().getFirst().record().sourceType()).as("newest first: this read itself")
                .isEqualTo("AUDIT_VIEWED");
        assertThat(trails.globalForAdmin(AdminRecordsQuery.of(SubjectType.CONTRACT), 0, 100, admin)
                .records()).allMatch(r -> r.record().subjectType()
                        == com.agricontract.audit.domain.model.SubjectType.CONTRACT);

        // #900: contractId, eventType and the half-open [from, to) window narrow the same page query.
        var mine = trails.globalForAdmin(new AdminRecordsQuery(null, contractId, null, null, null), 0, 100, admin);
        assertThat(mine.totalElements()).isEqualTo(3);
        assertThat(mine.records()).allMatch(r -> contractId.equals(r.record().subjectId()));
        String firstType = view.records().getFirst().record().sourceEventType();
        var ofType = trails.globalForAdmin(new AdminRecordsQuery(null, contractId, firstType, null, null), 0, 100,
                admin);
        assertThat(ofType.records()).isNotEmpty().allMatch(r -> firstType.equals(r.record().sourceEventType()));
        Instant created = view.records().getFirst().record().createdAt();
        assertThat(trails.globalForAdmin(new AdminRecordsQuery(null, contractId, null, created, created.plusSeconds(1)),
                0, 100, admin).records()).extracting(StoredAuditRecord::recordId)
                .contains(view.records().getFirst().recordId());
        assertThat(trails.globalForAdmin(new AdminRecordsQuery(null, contractId, null, null, created), 0, 100,
                admin).records()).extracting(StoredAuditRecord::recordId)
                .doesNotContain(view.records().getFirst().recordId());
        assertThat(trails.globalForAdmin(new AdminRecordsQuery(SubjectType.SYSTEM, contractId, null, null, null), 0, 100, admin)
                .totalElements()).as("a contract is never a SYSTEM subject").isZero();

        int views = count("source_type", "AUDIT_VIEWED");
        assertThatThrownBy(() -> trails.forAdmin(java.util.UUID.randomUUID().toString(), admin))
                .isInstanceOf(com.agricontract.audit.application.exception.AuditTrailNotFoundException.class);
        assertThat(count("source_type", "AUDIT_VIEWED")).as("a 404 read leaves no view").isEqualTo(views);
        assertThat(trails.verifyGlobal().valid()).isTrue();
    }

    /** #857: the rows of the list for the same filter, and one AUDIT_VIEWED for the whole file. */
    @Test
    void anAdminExport_hasEveryRowOfTheList_andIsChainedOnce() throws Exception {
        String contractId = (String) signedContractWithEvents().get("contractId");
        String admin = java.util.UUID.randomUUID().toString();
        var everything = new AdminRecordsQuery(null, null, null, Instant.EPOCH, Instant.now().plusSeconds(3600));
        int before = count("source_type", "AUDIT_VIEWED");

        var exported = trails.exportForAdmin(everything, admin);

        assertThat(count("source_type", "AUDIT_VIEWED")).isEqualTo(before + 1);
        assertThat(exported.getFirst().record().content()).as("newest first: this export itself")
                .containsEntry("adminUserId", admin).containsEntry("export", "CSV");
        var mine = new AdminRecordsQuery(null, contractId, null, Instant.EPOCH, Instant.now().plusSeconds(3600));
        assertThat(trails.exportForAdmin(mine, admin)).extracting(StoredAuditRecord::recordId).hasSize(3)
                .containsExactlyElementsOf(trails.globalForAdmin(mine, 0, 100, admin).records().stream()
                        .map(StoredAuditRecord::recordId).toList());
        assertThat(trails.verifyGlobal().valid()).isTrue();
    }

    @Test
    void rootEditingOrDeletingARow_isCaughtByTheChecks() throws Exception {
        Map<String, Object> signed = signedContractWithEvents();
        String contractId = (String) signed.get("contractId");
        List<String> ids = jdbc.queryForList("SELECT record_id FROM audit_record WHERE subject_id = ? ORDER BY"
                + " global_seq", String.class, contractId);
        try {
            root().update("UPDATE audit_record SET content = JSON_SET(content, '$.sellerDeclaredWeight', '1')"
                    + " WHERE record_id = ?", ids.get(1));
            var edited = trails.verifyForParty(contractId, (String) signed.get("buyerId"));
            assertThat(edited.valid()).isFalse();
            assertThat(edited.violations()).anyMatch(v -> v.recordId().equals(ids.get(1))
                    && v.reason() == com.agricontract.audit.application.dto.ChainVerificationResult.Reason.HASH_MISMATCH);

            root().update("DELETE FROM audit_record WHERE record_id = ?", ids.get(1));
            var deleted = trails.verifyForAdmin(contractId);
            assertThat(deleted.violations()).anyMatch(v -> v.recordId().equals(ids.get(2)) && v.reason()
                    == com.agricontract.audit.application.dto.ChainVerificationResult.Reason.PREV_SUBJECT_MISMATCH);
            assertThat(trails.verifyGlobal().valid()).isFalse();
        } finally {
            // Leave the shared table verifiable for the other tests: drop this contract's rows and everything after.
            Long first = jdbc.queryForObject("SELECT MIN(global_seq) FROM audit_record WHERE subject_id = ?",
                    Long.class, contractId);
            if (first != null) {
                root().update("DELETE FROM audit_record WHERE global_seq >= ?", first);
            }
        }
    }

    @BeforeEach
    void purge() {
        admin.purgeQueue(RabbitConfiguration.CONTRACT_SIGNED_QUEUE, false);
    }

    // ---- #255: the catalog events ----

    @Test
    void catalogEvents_fromEveryProducerExchange_chainOnTheirSubject_onceEach() throws Exception {
        Map<String, Map<String, Object>> samples = CatalogEventConsumerTest.samples();
        String contractId = (String) samples.get("milestone.seller_weighed").get("contractId");
        List<String> ids = new java.util.ArrayList<>();
        Map<String, String> idByType = new java.util.HashMap<>();
        // Delivered twice: a redelivery must not write a second record (#255, #972).
        Set<String> twice = Set.of("milestone.seller_weighed", "user.staff_account_changed",
                "reputation.governance_action_recorded");
        for (CatalogEvent event : CatalogEvent.ALL) {
            Map<String, Object> envelope = CatalogEventConsumerTest.envelope(event.eventType(),
                    samples.get(event.eventType()));
            ids.add((String) envelope.get("eventId"));
            idByType.put(event.eventType(), (String) envelope.get("eventId"));
            sendTo(event.exchange(), envelope);
            if (twice.contains(event.eventType())) {
                sendTo(event.exchange(), envelope);
            }
        }
        await().atMost(Duration.ofSeconds(30)).until(() -> ids.stream().allMatch(id -> count("source_event_id", id) == 1));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_record WHERE source_event_id IN ("
                + String.join(",", ids.stream().map(id -> "'" + id + "'").toList()) + ")", Integer.class))
                .as("one row per event, the repeated delivery included").isEqualTo(CatalogEvent.ALL.size());
        // The contract's records link to each other in global order: each prev_hash_subject is the record before.
        List<Map<String, Object>> chain = jdbc.queryForList("SELECT record_hash, prev_hash_subject FROM audit_record"
                + " WHERE subject_type = 'CONTRACT' AND subject_id = ? ORDER BY global_seq", contractId);
        assertThat(chain).hasSizeGreaterThan(10);
        for (int i = 1; i < chain.size(); i++) {
            assertThat(chain.get(i).get("prev_hash_subject")).isEqualTo(chain.get(i - 1).get("record_hash"));
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_record WHERE subject_type = 'SYSTEM'"
                + " AND source_type IN ('SECURITY_LOCK_TRIGGERED', 'EXTERNAL_VERIFIER_KEY_REGISTERED')"
                + " AND source_event_id IN (?, ?)", Integer.class, idByType.get("bank.security_lock_changed"),
                idByType.get("bank.verifier_key_registered"))).isEqualTo(2);
        // #972: the staff account change and the UNLOCK_EARLY step belong to their user, and the chains verify.
        String staffUser = (String) samples.get("user.staff_account_changed").get("userId");
        String unlockedUser = (String) samples.get("reputation.governance_action_recorded").get("targetUserId");
        assertThat(jdbc.queryForObject("SELECT CONCAT(subject_type, ' ', subject_id, ' ', source_type) FROM audit_record"
                + " WHERE source_event_id = ?", String.class, idByType.get("user.staff_account_changed")))
                .isEqualTo("USER " + staffUser + " STAFF_ACCOUNT_CHANGED");
        assertThat(jdbc.queryForObject("SELECT CONCAT(subject_type, ' ', subject_id, ' ', source_type) FROM audit_record"
                + " WHERE source_event_id = ?", String.class, idByType.get("reputation.governance_action_recorded")))
                .isEqualTo("USER " + unlockedUser + " REPUTATION_GOVERNANCE_ACTION");
        assertThat(verifyAuditChain.verifySubject(SubjectType.USER, staffUser).valid()).isTrue();
        assertThat(verifyAuditChain.verifyGlobal().valid()).isTrue();
        assertThat(jdbc.queryForObject("SELECT content FROM audit_record WHERE source_type = 'MILESTONE_EVENT'"
                + " AND source_event_type = 'milestone.settled' AND subject_id = ?", String.class, contractId))
                .doesNotContain("recipients").doesNotContain("@");
    }

    @Test
    void aBrokenCatalogEvent_goesToItsDlq_andWritesNothing() throws Exception {
        Map<String, Object> payload = CatalogEventConsumerTest.samples().get("remedy.finalized");
        payload.remove("remedyLegs");
        Map<String, Object> envelope = CatalogEventConsumerTest.envelope("remedy.finalized", payload);
        sendTo(CatalogEvent.CONTRACTS, envelope);

        deadLetter(CatalogEvent.queue("remedy.finalized"), envelope.get("eventId"));
        assertThat(count("source_event_id", (String) envelope.get("eventId"))).isZero();
    }

    private void sendTo(String exchange, Map<String, Object> event) throws Exception {
        Message message = MessageBuilder.withBody(JSON.writeValueAsBytes(event))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).build();
        rabbit.send(exchange, (String) event.get("eventType"), message);
    }

    @Test
    void sameEventDeliveredTwiceWritesOneRow() throws Exception {
        Map<String, Object> event = ContractSignedConsumerTest.validEvent();
        String eventId = (String) event.get("eventId");
        send(event);
        send(event);
        // A different event as a barrier: once it is stored, the two deliveries before it have been handled.
        Map<String, Object> barrier = ContractSignedConsumerTest.validEvent();
        send(barrier);
        awaitRows((String) barrier.get("eventId"), 1);

        assertThat(count("source_event_id", eventId)).isEqualTo(1);
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT subject_type, subject_id, source_type, source_event_type, source_hash FROM audit_record "
                        + "WHERE source_event_id = ?", eventId);
        assertThat(row).containsEntry("subject_type", "CONTRACT").containsEntry("source_type", "CONTRACT_SIGNED")
                .containsEntry("source_event_type", "contract.signed")
                .containsEntry("subject_id", ContractSignedConsumerTest.payload(event).get("contractId"))
                .containsEntry("source_hash", ContractSignedConsumerTest.payload(event).get("signedContentHash"));
    }

    @Test
    void twoDifferentEventsForTheSameContractWriteTwoRows() throws Exception {
        Map<String, Object> first = ContractSignedConsumerTest.validEvent();
        Map<String, Object> second = ContractSignedConsumerTest.validEvent();
        String contractId = (String) ContractSignedConsumerTest.payload(first).get("contractId");
        ContractSignedConsumerTest.payload(second).put("contractId", contractId);
        send(first);
        send(second);

        awaitRows(contractId, 2);
        assertThat(jdbc.queryForObject("SELECT COUNT(DISTINCT source_event_id) FROM audit_record WHERE subject_id = ?",
                Integer.class, contractId)).isEqualTo(2);
    }

    @Test
    void malformedPayloadGoesToTheDlqAfterOneAttempt() throws Exception {
        Map<String, Object> event = ContractSignedConsumerTest.validEvent();
        ContractSignedConsumerTest.payload(event).remove("signedContentHash");
        send(event);

        deadLetter(RabbitConfiguration.CONTRACT_SIGNED_QUEUE, event.get("eventId"));
        assertThat(count("source_event_id", (String) event.get("eventId"))).isZero();
    }

    private void awaitRows(String subjectOrEventId, int expected) {
        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_record WHERE subject_id = ? OR source_event_id = ?", Integer.class,
                subjectOrEventId, subjectOrEventId) >= expected);
    }

    private int count(String column, String value) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM audit_record WHERE " + column + " = ?", Integer.class, value);
    }

    private void send(Map<String, Object> event) throws Exception {
        Message message = MessageBuilder.withBody(JSON.writeValueAsBytes(event))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).build();
        rabbit.send(RabbitConfiguration.CONTRACTS_EXCHANGE, (String) event.get("eventType"), message);
    }

    // ---- #258: DLQ replay ----

    @Test
    void aDeadLetterIsReplayedOnlyWithAnAdmin_andASecondFailureComesBackToItsRow() throws Exception {
        String id = offContractMessage(RabbitConfiguration.CONTRACT_SIGNED_QUEUE);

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
        String id = offContractMessage(RabbitConfiguration.CONTRACT_SIGNED_QUEUE);
        act(id, "replay", "OPERATOR", "").andExpect(jsonPath("$.status").value("PROPOSED"));

        Map<String, Object> payload = CatalogEventConsumerTest.samples().get("user.staff_account_changed");
        payload.put("userId", DLQ_OPERATOR);
        payload.put("action", "LOCKED");
        Map<String, Object> lock = CatalogEventConsumerTest.envelope("user.staff_account_changed", payload);
        sendTo(CatalogEvent.USER, lock);

        await().atMost(Duration.ofSeconds(20)).until(() -> "OPEN".equals(jdbc.queryForObject(
                "SELECT status FROM dead_letter WHERE dead_letter_id = ?", String.class, id)));
    }

    @Test
    void deadLetters_onlyForStaffThroughTheGateway_andBadRequestsAre4xx() throws Exception {
        for (String role : List.of("BUYER", "SELLER", "INSPECTOR", "ARBITRATOR")) {
            dlq().perform(as(get(MESSAGES), role)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        for (String role : List.of("OPERATOR", "ADMIN")) {
            dlq().perform(as(get(MESSAGES), role)).andExpect(status().isOk());
        }
        dlq().perform(get(MESSAGES).header("X-User-Id", DLQ_OPERATOR).header("X-User-Role", "OPERATOR"))
                .andExpect(status().is4xxClientError());
        dlq().perform(as(get(MESSAGES + "?status=NOPE"), "OPERATOR")).andExpect(status().isBadRequest());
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
        return dlq().perform(as(post(MESSAGES + "/" + id + "/" + operation), role)
                .header("Idempotency-Key", UUID.randomUUID()).contentType(APPLICATION_JSON)
                .content("{" + extra + "\"reason\":\"consumer fixed in release 12\"}"));
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String role) {
        return request.header("X-Gateway-Secret", "test-only-gateway-secret").header("X-User-Role", role)
                .header("X-User-Id", "OPERATOR".equals(role) ? DLQ_OPERATOR : DLQ_ADMIN);
    }

    /** The record is the claim: the same lock event again must not cancel a proposal made after an unlock. */
    @Test
    void aRepeatedLockEventCancelsNothing() throws Exception {
        Map<String, Object> payload = CatalogEventConsumerTest.samples().get("user.staff_account_changed");
        payload.put("userId", DLQ_OPERATOR);
        payload.put("action", "LOCKED");
        Map<String, Object> lock = CatalogEventConsumerTest.envelope("user.staff_account_changed", payload);
        sendTo(CatalogEvent.USER, lock);
        awaitRows((String) lock.get("eventId"), 1);
        String id = offContractMessage(RabbitConfiguration.CONTRACT_SIGNED_QUEUE);
        act(id, "replay", "OPERATOR", "").andExpect(jsonPath("$.status").value("PROPOSED"));

        sendTo(CatalogEvent.USER, lock);
        // A barrier on the same queue: once it is stored, the repeat before it has been handled.
        payload.put("userId", UUID.randomUUID().toString());
        Map<String, Object> barrier = CatalogEventConsumerTest.envelope("user.staff_account_changed", payload);
        sendTo(CatalogEvent.USER, barrier);
        awaitRows((String) barrier.get("eventId"), 1);

        assertThat(jdbc.queryForObject("SELECT status FROM dead_letter WHERE dead_letter_id = ?", String.class, id))
                .isEqualTo("PROPOSED");
    }

    private MockMvc dlq() {
        return MockMvcBuilders.standaloneSetup(deadLetterController).setControllerAdvice(new AuditExceptionHandler())
                .addFilters(gatewayIdentityFilter).build();
    }
}
