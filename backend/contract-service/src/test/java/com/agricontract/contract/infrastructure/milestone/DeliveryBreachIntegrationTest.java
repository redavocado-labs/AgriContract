package com.agricontract.contract.infrastructure.milestone;

import com.agricontract.contract.application.dto.BreachCaseView;
import com.agricontract.contract.application.dto.BreachCaseCommands;
import com.agricontract.contract.application.usecase.ReportBreachCaseUseCase;
import com.agricontract.contract.application.usecase.ResolveBreachCaseUseCase;
import com.agricontract.contract.application.usecase.ReviewBreachCaseUseCase;
import com.agricontract.contract.application.usecase.ContestBreachDecisionUseCase;
import com.agricontract.contract.application.usecase.ExpireContestWindowsUseCase;
import com.agricontract.contract.application.service.RemedyDecisionFinalizer;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.BreachCaseStatus;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.breach.BreachSeverity;
import com.agricontract.contract.domain.model.breach.ContestStatus;
import com.agricontract.contract.domain.model.breach.DecisionSource;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.remedy.RemedyStatus;
import com.agricontract.contract.domain.repository.BreachCaseRepository;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.goods;
import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.input;
import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.inputMandatoryInspection;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agricontract.contract.application.dto.MilestoneEvidenceCommands;
import com.agricontract.contract.application.exception.MilestoneNotFoundException;
import com.agricontract.contract.application.port.EvidenceFileStore;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.EvidenceAttachment;
import com.agricontract.contract.application.service.MilestoneFunding;
import com.agricontract.contract.application.service.MilestoneReadAccess;
import com.agricontract.contract.application.service.MilestoneCleanSettlement;
import com.agricontract.contract.application.usecase.AutoConfirmMilestonesUseCase;
import com.agricontract.contract.application.usecase.ConfirmMilestoneCleanUseCase;
import com.agricontract.contract.application.service.MilestoneGuides;
import com.agricontract.contract.application.usecase.GetMilestoneDetailUseCase;
import com.agricontract.contract.application.usecase.ReadMilestoneEvidenceUseCase;
import com.agricontract.contract.application.usecase.RecordFileScanResultUseCase;
import com.agricontract.contract.application.usecase.RecordBuyerReceiptUseCase;
import com.agricontract.contract.application.usecase.RecordSellerWeighedUseCase;
import com.agricontract.contract.application.usecase.UploadMilestoneEvidenceUseCase;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.exception.MilestoneRequestInvalidException;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.milestone.EvidenceScanStatus;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.milestone.SettlementPath;
import com.agricontract.contract.domain.model.milestone.BuyerReceiptConsent;
import com.agricontract.contract.domain.model.milestone.CleanReceiptConsent;
import com.agricontract.contract.domain.model.milestone.SellerWeighConsent;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.terms.ContractTemplateProfile;
import com.agricontract.contract.domain.model.terms.ContractTermsRules;
import com.agricontract.contract.domain.model.terms.ContractTermsSnapshot;
import com.agricontract.contract.domain.model.terms.TermsCanonicalizer;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.infrastructure.config.BusinessCalendarConfiguration;
import com.agricontract.contract.infrastructure.config.MilestoneDeliveryConfiguration;
import com.agricontract.contract.infrastructure.consent.ConsentConfiguration;
import com.agricontract.contract.infrastructure.contract.FrozenSchemas;
import com.agricontract.contract.infrastructure.web.dto.MilestoneDetailResponse;
import com.agricontract.contract.infrastructure.messaging.FileScanResultConsumer;
import com.agricontract.contract.infrastructure.messaging.OutboxContractEventPublisher;
import com.agricontract.contract.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.contract.infrastructure.persistence.consent.JdbcConsentEvidenceRepository;
import com.agricontract.contract.infrastructure.persistence.idempotency.JdbcIdempotencyStore;
import com.agricontract.contract.infrastructure.persistence.mapper.ContractMapper;
import com.agricontract.contract.infrastructure.persistence.milestone.JdbcMilestoneEvidenceRepository;
import com.agricontract.contract.infrastructure.persistence.inspection.JdbcInspectionReportRepository;
import com.agricontract.contract.infrastructure.persistence.milestone.JdbcMilestoneRepository;
import com.agricontract.contract.infrastructure.persistence.milestone.JdbcSellerWeighDeclarationRepository;
import com.agricontract.contract.infrastructure.persistence.repository.ContractRepositoryImpl;
import com.agricontract.contract.infrastructure.persistence.signature.JdbcSignatureRepository;
import com.agricontract.contract.infrastructure.terms.ContractTermsConfiguration;
import com.agricontract.contract.infrastructure.terms.JcsTermsCanonicalizer;
import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.EventingAutoConfiguration;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * #240 on MySQL (D125): reportBreachCase, the SYSTEM decisions of the delivery and receipt timeouts, the SHORTFALL case
 * opened at settlement, the contest decided by another ARBITRATOR and the money of each path, through the real
 * repositories, outbox and constraints. file-service is a fake.
 */
@DataJpaTest(properties = "agricontract.eventing.outbox.enabled=false")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration({JacksonAutoConfiguration.class, EventingAutoConfiguration.class})
@Import({com.agricontract.contract.application.service.MilestoneBreachGuard.class, com.agricontract.contract.application.service.MilestoneSummaries.class, com.agricontract.contract.infrastructure.persistence.milestone.JdbcFundingCureRepository.class, com.agricontract.contract.infrastructure.persistence.remedy.JdbcRemedyDecisionRepository.class, com.agricontract.contract.application.service.ContractCompletion.class, com.agricontract.contract.infrastructure.persistence.forcemajeure.JdbcForceMajeureClaimRepository.class, com.agricontract.contract.application.service.ForceMajeureOutcome.class, com.agricontract.contract.application.service.Level15Inspections.class, com.agricontract.contract.application.service.DisputeExitStep.class, com.agricontract.contract.application.service.MilestoneContestStep.class, com.agricontract.contract.infrastructure.persistence.inspection.JdbcLevel15RequestRepository.class, com.agricontract.contract.infrastructure.persistence.inspection.JdbcLevel15AssignmentRepository.class, com.agricontract.contract.infrastructure.persistence.dispute.JdbcSettlementProposalRepository.class, com.agricontract.contract.infrastructure.persistence.breach.JdbcBreachCaseRepository.class, com.agricontract.contract.infrastructure.persistence.remedy.JdbcRemedyDecisionRepository.class, com.agricontract.contract.infrastructure.persistence.inspection.JdbcInspectionReportRepository.class,
        BusinessCalendarConfiguration.class, SpringTransactionRunner.class, MilestoneFunding.class,
        JdbcMilestoneRepository.class, JdbcInspectionReportRepository.class, com.agricontract.contract.infrastructure.persistence.breach.JdbcBreachCaseRepository.class, OutboxContractEventPublisher.class, ContractRepositoryImpl.class,
        JdbcSignatureRepository.class, ContractMapper.class, JcsTermsCanonicalizer.class,
        ContractTermsConfiguration.class, ConsentConfiguration.class, MilestoneDeliveryConfiguration.class,
        JdbcMilestoneEvidenceRepository.class, JdbcSellerWeighDeclarationRepository.class,
        JdbcConsentEvidenceRepository.class, JdbcIdempotencyStore.class, UploadMilestoneEvidenceUseCase.class,
        RecordSellerWeighedUseCase.class, RecordBuyerReceiptUseCase.class, ConfirmMilestoneCleanUseCase.class,
        AutoConfirmMilestonesUseCase.class, MilestoneCleanSettlement.class, EvidenceAttachment.class, RecordFileScanResultUseCase.class,
        MilestoneReadAccess.class, GetMilestoneDetailUseCase.class, MilestoneGuides.class, ReadMilestoneEvidenceUseCase.class,
        FileScanResultConsumer.class, ReportBreachCaseUseCase.class, ResolveBreachCaseUseCase.class,
        ReviewBreachCaseUseCase.class, ContestBreachDecisionUseCase.class, ExpireContestWindowsUseCase.class,
        RemedyDecisionFinalizer.class, com.agricontract.contract.application.service.DeliveryBreachSettlement.class,
        com.agricontract.contract.application.service.RemedySettlement.class, DeliveryBreachIntegrationTest.Fakes.class})
@Testcontainers
class DeliveryBreachIntegrationTest {
    private static final String BUYER = "0b7e3b7a-1c1e-4c5e-9f0a-3d2b1a0c9e8f";
    private static final String SELLER = "5a4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "root");
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    /** file-service: one fileId per (user, key), PROCESSING; confirm-attached recorded, or failing on demand. */
    static class FakeFileStore implements EvidenceFileStore {
        final List<String> confirmed = new ArrayList<>();
        int stored;
        boolean confirmFails;

        @Override
        public StoredFile storeOnBehalfOf(String actingUserId, String idempotencyKey, String contentType,
                                          long contentLength, InputStream body) {
            stored++;
            return new StoredFile(UUID.nameUUIDFromBytes((actingUserId + "|" + idempotencyKey)
                    .getBytes(StandardCharsets.UTF_8)).toString(), EvidenceScanStatus.PROCESSING);
        }

        @Override
        public void confirmAttached(String fileId) {
            if (confirmFails) {
                throw new IllegalStateException("file-service down");
            }
            confirmed.add(fileId);
        }

        @Override
        public FileContent read(String fileId) {
            byte[] bytes = ("bytes of " + fileId).getBytes(StandardCharsets.UTF_8);
            return new FileContent("image/jpeg", bytes.length, new ByteArrayInputStream(bytes));
        }
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        FakeFileStore fakeFileStore() {
            return new FakeFileStore();
        }
    }

    @Autowired UploadMilestoneEvidenceUseCase upload;
    @Autowired RecordSellerWeighedUseCase weigh;
    @Autowired RecordBuyerReceiptUseCase receive;
    @Autowired ConfirmMilestoneCleanUseCase confirm;
    @Autowired AutoConfirmMilestonesUseCase autoConfirm;
    @Autowired com.agricontract.calendar.VietnamBusinessDays calendar;
    @Autowired FileScanResultConsumer scans;
    @Autowired EvidenceAttachment attachment;
    @Autowired GetMilestoneDetailUseCase detail;
    @Autowired ReadMilestoneEvidenceUseCase readEvidence;
    @Autowired FakeFileStore fileStore;
    @Autowired MilestoneFunding funding;
    @Autowired JdbcMilestoneRepository milestones;
    @Autowired JdbcSellerWeighDeclarationRepository declarations;
    @Autowired ContractRepositoryImpl contracts;
    @Autowired TransactionRunner transactions;
    @Autowired TermsCanonicalizer canonicalizer;
    @Autowired ContractTermsRules rules;
    @Autowired ContractTemplateProfile template;
    @Autowired JdbcTemplate jdbc;
    @Autowired ReportBreachCaseUseCase report;
    @Autowired ReviewBreachCaseUseCase review;
    @Autowired ResolveBreachCaseUseCase resolve;
    @Autowired ContestBreachDecisionUseCase contest;
    @Autowired ExpireContestWindowsUseCase expireWindows;
    @Autowired BreachCaseRepository breachCases;
    @Autowired RemedyDecisionRepository remedyDecisions;

    private Contract contract;
    private Milestone first;
    private Milestone second;

    /** An ACTIVE contract whose first milestone is funded (IN_PROGRESS); the second is still CREATED. */
    @BeforeEach
    void setUp() {
        fileStore.confirmed.clear();
        fileStore.confirmFails = false;
        contract = offered();
        jdbc.update("UPDATE contracts SET status = 'ACTIVE' WHERE contract_id = ?", id());
        Contract active = contracts.findById(contract.getContractId()).orElseThrow();
        List<Milestone> planned = transactions.inTransaction(
                () -> funding.planOnActivation(active, Instant.now(), id(), null));
        first = planned.get(0);
        second = planned.get(1);
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("UPDATE milestone SET funding_status = 'LOCKED', effective_unit_price = 95000.00,"
                + " batch_amount = 902500000, funding_requested_at = ?, funding_locked_at = ?, status = 'IN_PROGRESS'"
                + " WHERE milestone_id = ?", now, now, first.milestoneId());
    }

    private static final String ARBITRATOR = "7d1e2f3a-4b5c-4d6e-8f70-819a2b3c4d5e";
    private static final String OTHER_ARBITRATOR = "8e2f3a4b-5c6d-4e7f-9a81-92ab3c4d5e6f";

    @Test
    void theBuyer_cannotReportNonDelivery_beforeTheDeliveryDeadline() throws Exception {
        assertCode(() -> report.execute(reportCommand(BUYER, SignerRole.SELLER, BreachReasonCode.NON_DELIVERY,
                List.of())), "BREACH_REPORT_TOO_EARLY");
        assertThat(breachCases.findAllByMilestoneId(first.milestoneId())).isEmpty();
    }

    @Test
    void nonDeliveryAfterTheDeadline_isDecidedBySystem_holdsTheWeighing_andFinalizesToRefundAndPenalty() throws Exception {
        assertThat(guideOf(first, SELLER, "SELLER"))
                .isEqualTo("WEIGH, CLAIM_FORCE_MAJEURE, REPORT_BREACH | SELLER WEIGH");
        assertThat(guideOf(first, BUYER, "BUYER")).isEqualTo("REPORT_BREACH | SELLER WEIGH");
        overdue(first);

        BreachCaseView decided = report.execute(reportCommand(BUYER, SignerRole.SELLER, BreachReasonCode.NON_DELIVERY,
                List.of()));
        assertThat(guideOf(first, SELLER, "SELLER")).isEqualTo("CONTEST, CLAIM_FORCE_MAJEURE | SELLER CONTEST_WINDOW");
        assertThat(guideOf(first, BUYER, "BUYER")).isEqualTo(" | SELLER CONTEST_WINDOW");

        assertThat(decided.status()).isEqualTo(BreachCaseStatus.RESOLVED);
        assertThat(decided.decisionSource()).isEqualTo(DecisionSource.SYSTEM);
        assertThat(decided.finalBreachingRole()).isEqualTo(SignerRole.SELLER);
        assertThat(decided.contestStatus()).isEqualTo(ContestStatus.OPEN);
        var pending = remedyDecisions.findByBreachCaseId(decided.breachCaseId()).orElseThrow();
        assertThat(pending.status()).isEqualTo(RemedyStatus.PENDING_CONTEST);
        assertThat(pending.buyerRefund().wire()).isEqualTo("902500000.00");
        assertThat(pending.sellerDepositForfeited().wire()).as("6%% x 95,000 x 1,000 kg").isEqualTo("5700000.00");
        FrozenSchemas.assertEvent("breachReported", outbox("breach.reported").get(0));
        FrozenSchemas.assertCommand("breachNoticeRequested", outbox("notification.breach_notice_requested").get(0));
        assertCode(() -> weighedByTheSeller(first), "MILESTONE_ACTION_NOT_ALLOWED");

        closeWindow(decided);
        expireWindows.execute();

        assertThat(remedyDecisions.findByBreachCaseId(decided.breachCaseId()).orElseThrow().status())
                .isEqualTo(RemedyStatus.FINALIZED);
        Milestone settled = reload(first);
        assertThat(settled.status()).isEqualTo(MilestoneStatus.SETTLED);
        assertThat(settled.settlement().path()).isEqualTo(SettlementPath.BREACH_DECISION);
        assertThat(settled.settlement().sellerAmount().wire()).isEqualTo("0.00");
        assertThat(settled.settlement().buyerRefundAmount().wire()).isEqualTo("902500000.00");
        List<JsonNode> finalized = outbox("remedy.finalized");
        assertThat(finalized).hasSize(1);
        FrozenSchemas.assertEvent("remedyFinalized", finalized.get(0));
        assertThat(finalized.get(0).at("/payload/decisionSource").asText()).isEqualTo("SYSTEM");
        assertThat(finalized.get(0).at("/payload/breachReasonCode").asText()).isEqualTo("NON_DELIVERY");
        assertThat(finalized.get(0).at("/payload/reputationEligible").asBoolean()).isTrue();
    }

    @Test
    void failureToReceiveWithACertificate_isDecidedBySystem_andAContestGoesToAnArbitratorNotAnInspection() throws Exception {
        weighedWithCertificate(first);
        assertThat(guideOf(first, SELLER, "SELLER"))
                .isEqualTo("CORRECT_WEIGHT, CLAIM_FORCE_MAJEURE, REPORT_BREACH | BUYER RECEIVE");
        assertThat(guideOf(first, BUYER, "BUYER")).isEqualTo("RECEIVE, REPORT_BREACH | BUYER RECEIVE");
        receiveWindowPassed(first);

        BreachCaseView decided = report.execute(reportCommand(SELLER, SignerRole.BUYER,
                BreachReasonCode.FAILURE_TO_RECEIVE, List.of()));
        assertThat(decided.decisionSource()).isEqualTo(DecisionSource.SYSTEM);
        assertThat(decided.finalBreachingRole()).isEqualTo(SignerRole.BUYER);
        var pending = remedyDecisions.findByBreachCaseId(decided.breachCaseId()).orElseThrow();
        assertThat(pending.sellerPayment().wire()).as("9,500 kg x 95,000, capped at the batch")
                .isEqualTo("902500000.00");
        assertThat(pending.sellerDepositForfeited().wire()).as("no money penalty for the buyer").isEqualTo("0.00");
        assertCode(() -> buyerReceives(first, "9500"), "MILESTONE_ACTION_NOT_ALLOWED");

        contest.contest(new BreachCaseCommands.Contest(id(), decided.breachCaseId(), BUYER, UUID.randomUUID(),
                "The truck never reached our warehouse", List.of()));

        BreachCase contested = breachCases.findById(decided.breachCaseId()).orElseThrow();
        assertThat(contested.status()).isEqualTo(BreachCaseStatus.UNDER_REVIEW);
        assertThat(guideOf(first, BUYER, "BUYER")).isEqualTo("ADD_CONTEST_EVIDENCE | ARBITRATOR DECISION");
        assertThat(contested.contestStatus()).isEqualTo(ContestStatus.CONTESTED);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox WHERE event_type ="
                + " 'inspection.level1_5_requested' AND envelope LIKE ?", Integer.class, "%" + id() + "%")).isZero();

        resolve.execute(resolveCommand(decided, ARBITRATOR, null));

        BreachCase noFault = breachCases.findById(decided.breachCaseId()).orElseThrow();
        assertThat(noFault.status()).isEqualTo(BreachCaseStatus.RESOLVED);
        assertThat(noFault.finalBreachingRole()).isNull();
        assertThat(jdbc.queryForObject("SELECT status FROM remedy_decision WHERE remedy_decision_id = ?",
                String.class, pending.remedyDecisionId())).isEqualTo("SUPERSEDED");
        assertThat(reload(first).status()).as("nothing moves: the buyer can still receive")
                .isEqualTo(MilestoneStatus.SELLER_WEIGHED);
        assertThat(guideOf(first, BUYER, "BUYER")).isEqualTo("RECEIVE, REPORT_BREACH | BUYER RECEIVE");
        buyerReceives(first, "9500");
        assertThat(reload(first).status()).isEqualTo(MilestoneStatus.BUYER_RECEIVED);
    }

    @Test
    void failureToReceiveWithoutACertificate_goesToTheArbitrator_andAContestNeedsAnotherOne() throws Exception {
        weighedByTheSeller(first);
        receiveWindowPassed(first);

        BreachCaseView reported = report.execute(reportCommand(SELLER, SignerRole.BUYER,
                BreachReasonCode.FAILURE_TO_RECEIVE, List.of()));
        assertThat(reported.status()).isEqualTo(BreachCaseStatus.REPORTED);
        review.execute(new BreachCaseCommands.Review(id(), reported.breachCaseId(), ARBITRATOR, UUID.randomUUID()));
        resolve.execute(resolveCommand(reported, ARBITRATOR, SignerRole.BUYER));
        BreachCase decided = breachCases.findById(reported.breachCaseId()).orElseThrow();
        assertThat(decided.contestStatus()).isEqualTo(ContestStatus.OPEN);
        assertThat(remedyDecisions.findByBreachCaseId(decided.breachCaseId()).orElseThrow().status())
                .isEqualTo(RemedyStatus.PENDING_CONTEST);

        contest.contest(new BreachCaseCommands.Contest(id(), decided.breachCaseId(), BUYER, UUID.randomUUID(),
                "We were never told the goods had left", List.of()));
        assertCode(() -> resolve.execute(resolveCommand(decided, ARBITRATOR, SignerRole.BUYER)), "SAME_ARBITRATOR");
        resolve.execute(resolveCommand(decided, OTHER_ARBITRATOR, SignerRole.BUYER));

        var finalDecision = remedyDecisions.findByBreachCaseId(decided.breachCaseId()).orElseThrow();
        assertThat(finalDecision.status()).as("the decision after a contest is final").isEqualTo(RemedyStatus.FINALIZED);
        assertThat(breachCases.findById(decided.breachCaseId()).orElseThrow().contestStatus())
                .isEqualTo(ContestStatus.CONTESTED);
        Milestone settled = reload(first);
        assertThat(settled.status()).isEqualTo(MilestoneStatus.SETTLED);
        assertThat(settled.settlement().sellerAmount().wire()).isEqualTo("902500000.00");
        FrozenSchemas.assertEvent("remedyFinalized", outbox("remedy.finalized").get(0));
    }

    @Test
    void aShortfallOverTheThreshold_opensACaseAtSettlement_andTheArbitratorPricesOnlyTheMissingPart() throws Exception {
        String photo = uploadReady(SELLER, first);
        weigh.execute(weighCommand(first, "900", photo, null, UUID.randomUUID()));
        buyerReceives(first, "900");
        confirm.execute(confirmCommand(first, BUYER, UUID.randomUUID()));
        assertThat(reload(first).status()).isEqualTo(MilestoneStatus.SETTLED);

        BreachCase shortfall = breachCases.findByMilestoneId(first.milestoneId()).orElseThrow();
        assertThat(shortfall.breachReasonCode()).isEqualTo(BreachReasonCode.SHORTFALL);
        assertThat(shortfall.requestedBy().name()).isEqualTo("SYSTEM");
        assertThat(shortfall.status()).isEqualTo(BreachCaseStatus.REPORTED);
        assertThat(breachCases.existsUndecidedShortfall(id())).isTrue();

        review.execute(new BreachCaseCommands.Review(id(), shortfall.breachCaseId(), ARBITRATOR, UUID.randomUUID()));
        resolve.execute(resolveCommand(shortfall, ARBITRATOR, SignerRole.SELLER));
        var pending = remedyDecisions.findByBreachCaseId(shortfall.breachCaseId()).orElseThrow();
        assertThat(pending.sellerDepositForfeited().wire()).as("6%% x 95,000 x 100 missing kg").isEqualTo("570000.00");
        assertThat(pending.buyerRefund().wire()).isEqualTo("0.00");

        closeWindow(breachCases.findById(shortfall.breachCaseId()).orElseThrow());
        expireWindows.execute();
        assertThat(remedyDecisions.findByBreachCaseId(shortfall.breachCaseId()).orElseThrow().status())
                .isEqualTo(RemedyStatus.FINALIZED);
        assertThat(breachCases.existsUndecidedShortfall(id())).isFalse();
    }

    @Test
    void aLateDeliveryReport_isReputationOnly_andASecondReportWaitsForTheFirst() throws Exception {
        receivedByTheBuyer(first, "9500");
        confirm.execute(confirmCommand(first, BUYER, UUID.randomUUID()));

        BreachCaseView late = report.execute(reportCommand(BUYER, SignerRole.SELLER, BreachReasonCode.LATE_DELIVERY,
                List.of()));
        assertThat(late.status()).isEqualTo(BreachCaseStatus.REPORTED);
        assertThat(MilestoneDetailResponse.from(detail.execute(id(), first.milestoneId(), BUYER,
                java.util.Set.of("BUYER"))).breachCaseId()).as("the detail points to the latest case")
                .isEqualTo(late.breachCaseId());
        assertCode(() -> report.execute(reportCommand(BUYER, SignerRole.SELLER, BreachReasonCode.SIDE_SELLING,
                List.of())), "BREACH_CASE_ACTION_NOT_ALLOWED");

        review.execute(new BreachCaseCommands.Review(id(), late.breachCaseId(), ARBITRATOR, UUID.randomUUID()));
        resolve.execute(resolveCommand(late, ARBITRATOR, SignerRole.SELLER));
        var pending = remedyDecisions.findByBreachCaseId(late.breachCaseId()).orElseThrow();
        assertThat(pending.legs()).as("fault and reputation only, no money").isEmpty();
        closeWindow(breachCases.findById(late.breachCaseId()).orElseThrow());
        expireWindows.execute();
        JsonNode finalized = outbox("remedy.finalized").get(0);
        FrozenSchemas.assertEvent("remedyFinalized", finalized);
        assertThat(finalized.at("/payload/reputationEligible").asBoolean()).isTrue();
        assertThat(finalized.at("/payload/remedyLegs")).isEmpty();
    }

    @Test
    void aReportOutsideItsRules_isRefused() throws Exception {
        assertThatThrownBy(() -> report.execute(reportCommand(SELLER, SignerRole.BUYER, BreachReasonCode.NON_DELIVERY,
                List.of()))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> report.execute(reportCommand(BUYER, SignerRole.BUYER, BreachReasonCode.LATE_DELIVERY,
                List.of()))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> report.execute(reportCommand(BUYER, SignerRole.SELLER,
                BreachReasonCode.QUALITY_BELOW_COMMITTED, List.of()))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> report.execute(new BreachCaseCommands.Report(id(), "not-a-party", UUID.randomUUID(),
                first.milestoneId(), SignerRole.SELLER, BreachReasonCode.LATE_DELIVERY, BreachSeverity.MINOR,
                List.of()))).isInstanceOf(com.agricontract.contract.domain.exception.UnauthorizedContractAccessException.class);
    }

    @Test
    void theSameKeyReplays_theSameCase() throws Exception {
        overdue(first);
        UUID key = UUID.randomUUID();
        var command = new BreachCaseCommands.Report(id(), BUYER, key, first.milestoneId(), SignerRole.SELLER,
                BreachReasonCode.NON_DELIVERY, BreachSeverity.MATERIAL, List.of());

        BreachCaseView once = report.execute(command);
        BreachCaseView again = report.execute(command);

        assertThat(again.breachCaseId()).isEqualTo(once.breachCaseId());
        assertThat(breachCases.findAllByMilestoneId(first.milestoneId())).hasSize(1);
    }

    private BreachCaseCommands.Report reportCommand(String actor, SignerRole alleged, BreachReasonCode reason,
                                                    List<String> files) {
        return new BreachCaseCommands.Report(id(), actor, UUID.randomUUID(), first.milestoneId(), alleged, reason,
                BreachSeverity.MATERIAL, files);
    }

    private BreachCaseCommands.Resolve resolveCommand(BreachCase c, String arbitrator, SignerRole role) {
        return resolveCommand(BreachCaseView.from(c), arbitrator, role);
    }

    private BreachCaseCommands.Resolve resolveCommand(BreachCaseView c, String arbitrator, SignerRole role) {
        return new BreachCaseCommands.Resolve(id(), c.breachCaseId(), arbitrator, UUID.randomUUID(), role,
                DecisionSource.ARBITRATOR, List.of("record reviewed"));
    }

    /** The delivery deadline of the milestone is long gone (no grace, no funding delay). */
    private void overdue(Milestone milestone) {
        jdbc.update("UPDATE milestone SET funding_scheduled_date = ?, expected_delivery_date = ?, grace_days = 0,"
                + " funding_delay_business_days = 0 WHERE milestone_id = ?", java.time.LocalDate.now().minusDays(40),
                java.time.LocalDate.now().minusDays(30), milestone.milestoneId());
    }

    /** The seller declares 9500 kg (the batch is 9500 x 95,000 = 902,500,000), the buyer receives the given weight. */
    private void receivedByTheBuyer(Milestone milestone, String buyerKg) throws Exception {
        weighedByTheSeller(milestone);
        buyerReceives(milestone, buyerKg);
    }

    private void buyerReceives(Milestone milestone, String buyerKg) throws Exception {
        String photo = uploadReady(BUYER, milestone);
        receive.execute(receiveCommand(milestone, buyerKg, photo, null, UUID.randomUUID()));
    }

    private void weighedWithCertificate(Milestone milestone) throws Exception {
        String photo = uploadReady(SELLER, milestone);
        String certificate = uploadReady(SELLER, milestone);
        weigh.execute(weighCommand(milestone, "9500", photo, certificate, UUID.randomUUID()));
    }

    /** The first declaration was made long enough ago for the receive window to have closed. */
    private void receiveWindowPassed(Milestone milestone) {
        Timestamp past = Timestamp.from(Instant.now().minus(java.time.Duration.ofDays(20)));
        jdbc.update("UPDATE milestone SET seller_first_declared_at = ? WHERE milestone_id = ?", past,
                milestone.milestoneId());
    }

    private void closeWindow(BreachCase c) {
        closeWindow(BreachCaseView.from(c));
    }

    private void closeWindow(BreachCaseView c) {
        jdbc.update("UPDATE breach_case SET contest_deadline = ? WHERE breach_case_id = ?",
                Timestamp.from(Instant.now().minusSeconds(60)), c.breachCaseId());
    }

    private List<JsonNode> outbox(String type) {
        return jdbc.queryForList("SELECT envelope FROM event_outbox WHERE event_type = ? AND envelope LIKE ?"
                + " ORDER BY id", String.class, type, "%" + id() + "%").stream().map(json -> {
                    try {
                        return new ObjectMapper().readTree(json);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }).toList();
    }

    private MilestoneEvidenceCommands.Confirm confirmCommand(Milestone milestone, String actor, UUID key) {
        return confirmCommandWithHash(milestone, actor, key, hashOf(milestone));
    }

    private MilestoneEvidenceCommands.Confirm confirmCommandWithHash(Milestone milestone, String actor, UUID key,
                                                                    String hash) {
        return new MilestoneEvidenceCommands.Confirm(milestone.contractId(), milestone.milestoneId(), actor, key,
                "1.1", hash);
    }

    private String hashOf(Milestone milestone) {
        Milestone current = reload(milestone);
        return CleanReceiptConsent.contentHash(current.milestoneId(), current.sellerWeighing().declarationCount(),
                current.sellerWeighing().declaredWeight(), current.buyerReceipt().receivedWeight());
    }

    private List<JsonNode> events(String type) {
        return jdbc.queryForList("SELECT envelope FROM event_outbox WHERE event_type = ? AND aggregate_id = ?",
                String.class, type, first.milestoneId()).stream().map(json -> {
                    try {
                        return new ObjectMapper().readTree(json);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }).toList();
    }

    // ---- helpers ----

    /** The seller weighs 9500 kg with a ready photo; returns the photo's id. */
    private String weighedByTheSeller(Milestone milestone) throws Exception {
        String photo = uploadReady(SELLER, milestone);
        weigh.execute(weighCommand(milestone, "9500", photo, null, UUID.randomUUID()));
        return photo;
    }

    private MilestoneEvidenceCommands.Receive receiveCommand(Milestone milestone, String weight, String photo,
                                                             String certificate, UUID key) {
        return receiveCommand(milestone, BUYER, weight, photo, certificate, key);
    }

    private MilestoneEvidenceCommands.Receive receiveCommand(Milestone milestone, String actor, String weight,
                                                             String photo, String certificate, UUID key) {
        BigDecimal kg = new BigDecimal(weight);
        return new MilestoneEvidenceCommands.Receive(id(), milestone.milestoneId(), actor, key, kg, photo,
                certificate, "1.0", BuyerReceiptConsent.contentHash(milestone.milestoneId(), kg, photo, certificate));
    }

    private String uploadReady(String actor, Milestone milestone) throws Exception {
        String fileId = uploadFile(actor, milestone, UUID.randomUUID()).fileId();
        scans.onReady(message(ready(fileId)));
        return fileId;
    }

    private MilestoneEvidenceCommands.Uploaded uploadFile(String actor, Milestone milestone, UUID key) throws Exception {
        byte[] bytes = "jpeg".getBytes(StandardCharsets.UTF_8);
        return upload.execute(new MilestoneEvidenceCommands.Upload(id(), milestone.milestoneId(), actor, key,
                "image/jpeg", bytes.length), new ByteArrayInputStream(bytes));
    }

    private MilestoneEvidenceCommands.Weigh weighCommand(Milestone milestone, String weight, String photo,
                                                         String certificate, UUID key) {
        return weighCommand(milestone, SELLER, weight, photo, certificate, key);
    }

    private MilestoneEvidenceCommands.Weigh weighCommand(Milestone milestone, String actor, String weight,
                                                         String photo, String certificate, UUID key) {
        BigDecimal kg = new BigDecimal(weight);
        return new MilestoneEvidenceCommands.Weigh(id(), milestone.milestoneId(), actor, key, kg, photo, certificate,
                "1.0", SellerWeighConsent.contentHash(milestone.milestoneId(), kg, photo, certificate));
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String code) {
        assertThatThrownBy(call).satisfies(e -> assertThat(e instanceof ContractConflictException conflict
                ? conflict.getCode() : ((MilestoneRequestInvalidException) e).getCode()).isEqualTo(code));
    }

    private Milestone reload(Milestone milestone) {
        return milestones.findById(milestone.milestoneId()).orElseThrow();
    }

    private EventEnvelope ready(String fileId) {
        return envelope("file.ready", readyPayload(fileId));
    }

    private static Map<String, Object> readyPayload(String fileId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("fileId", fileId);
        payload.put("uploadedBy", SELLER);
        payload.put("ingestChannel", "DIRECT_UPLOAD");
        payload.put("contentType", "image/jpeg");
        payload.put("fileSize", 4);
        return payload;
    }

    private static EventEnvelope envelope(String eventType, Map<String, Object> payload) {
        return new EventEnvelope(UUID.randomUUID(), eventType, 1, Instant.now(), "file-service",
                payload.get("fileId").toString(), null, null, null, payload);
    }

    private static Message message(EventEnvelope envelope) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        return new Message(new EventEnvelopeCodec().toJson(envelope).getBytes(), properties);
    }

    private String id() {
        return contract.getContractId().value();
    }

    private Contract offered() {
        return offered(input());
    }

    private Contract offered(com.agricontract.contract.domain.model.terms.ContractTermsInput negotiated) {
        CanonicalTerms terms = CanonicalTerms.of(ContractTermsSnapshot.assemble(negotiated, goods(), template, rules),
                canonicalizer);
        Contract offered = Contract.offerCoffee(new ContractId(UUID.randomUUID().toString()),
                goods().listingId().toString(), BUYER, SELLER, "HTX Mua", "HTX Bán", "buyer@example.com",
                "seller@example.com", terms);
        contracts.save(offered);
        return offered;
    }

    /** What the detail offers this caller and what it waits for (#1052): "ACTION, ... | WAITING_ON STEP". */
    private String guideOf(Milestone milestone, String actor, String role) {
        MilestoneDetailResponse r = MilestoneDetailResponse.from(detail.execute(id(), milestone.milestoneId(), actor,
                java.util.Set.of(role)));
        return String.join(", ", r.availableActions()) + " | " + (r.nextStep() == null ? "-"
                : r.nextStep().waitingOn() + " " + r.nextStep().type());
    }
}
