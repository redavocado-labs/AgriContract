package com.agricontract.contract.infrastructure.milestone;

import com.agricontract.contract.application.dto.BreachCaseView;
import com.agricontract.contract.application.dto.BreachCaseCommands;
import com.agricontract.contract.application.dto.ForceMajeureCommands;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureConsent;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureDecision;
import java.time.LocalDate;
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
 * #244 on MySQL (D127): the seller's force majeure claim, the ARBITRATOR's decision, the contest decided by another
 * ARBITRATOR, what a final decision does to the milestone and its money, and the #240 decision a claim holds, through
 * the real repositories, outbox and constraints. file-service is a fake.
 */
@DataJpaTest(properties = "agricontract.eventing.outbox.enabled=false")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration({JacksonAutoConfiguration.class, EventingAutoConfiguration.class})
@Import({com.agricontract.contract.application.service.MilestoneBreachGuard.class, com.agricontract.contract.application.service.MilestoneSummaries.class, com.agricontract.contract.infrastructure.persistence.milestone.JdbcFundingCureRepository.class, com.agricontract.contract.infrastructure.persistence.remedy.JdbcRemedyDecisionRepository.class, com.agricontract.contract.application.service.ContractCompletion.class, com.agricontract.contract.application.service.Level15Inspections.class, com.agricontract.contract.application.service.DisputeExitStep.class, com.agricontract.contract.application.service.MilestoneContestStep.class, com.agricontract.contract.infrastructure.persistence.inspection.JdbcLevel15RequestRepository.class, com.agricontract.contract.infrastructure.persistence.inspection.JdbcLevel15AssignmentRepository.class, com.agricontract.contract.infrastructure.persistence.dispute.JdbcSettlementProposalRepository.class, com.agricontract.contract.infrastructure.persistence.breach.JdbcBreachCaseRepository.class, com.agricontract.contract.infrastructure.persistence.remedy.JdbcRemedyDecisionRepository.class, com.agricontract.contract.infrastructure.persistence.inspection.JdbcInspectionReportRepository.class,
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
        com.agricontract.contract.application.service.RemedySettlement.class, ForceMajeureIntegrationTest.Fakes.class, com.agricontract.contract.infrastructure.persistence.forcemajeure.JdbcForceMajeureClaimRepository.class, com.agricontract.contract.application.service.ForceMajeureOutcome.class, com.agricontract.contract.application.usecase.ClaimForceMajeureUseCase.class, com.agricontract.contract.application.usecase.ResolveForceMajeureUseCase.class, com.agricontract.contract.application.usecase.ListForceMajeureClaimsForArbitrationUseCase.class, com.agricontract.contract.application.usecase.ApplyForceMajeureDecisionsUseCase.class, com.agricontract.contract.application.usecase.ListBreachCasesForArbitrationUseCase.class})
@Testcontainers
class ForceMajeureIntegrationTest {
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
    @Autowired com.agricontract.contract.application.usecase.ClaimForceMajeureUseCase claimFm;
    @Autowired com.agricontract.contract.application.usecase.ResolveForceMajeureUseCase resolveFm;
    @Autowired com.agricontract.contract.application.usecase.ListForceMajeureClaimsForArbitrationUseCase fmQueue;
    @Autowired com.agricontract.contract.application.usecase.ListBreachCasesForArbitrationUseCase breachQueue;
    @Autowired com.agricontract.contract.application.usecase.ApplyForceMajeureDecisionsUseCase applyFm;
    @Autowired com.agricontract.contract.domain.repository.ForceMajeureClaimRepository fmClaims;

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
    void anApprovedTotalLoss_waitsForTheWindow_thenEndsTheMilestoneAndRefundsTheBuyer_withNoFault() throws Exception {
        String claimId = claim(first, LocalDate.now(ICT), BigDecimal.ZERO, null);

        Milestone pending = reload(first);
        assertThat(pending.status()).isEqualTo(MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW);
        FrozenSchemas.assertEvent("milestoneForceMajeureClaimed", outbox("milestone.force_majeure_claimed").get(0));
        assertThat(outbox("notification.milestone_status_requested")).anySatisfy(
                m -> assertThat(m.at("/payload/statusType").asText()).isEqualTo("FORCE_MAJEURE"));
        assertCode(() -> report.execute(reportCommand(BUYER, SignerRole.SELLER, BreachReasonCode.NON_DELIVERY,
                List.of())), "FORCE_MAJEURE_PENDING");
        assertCode(() -> claim(first, LocalDate.now(ICT), BigDecimal.ZERO, null), "FORCE_MAJEURE_CLAIM_LIMIT");
        assertThat(breachQueue.execute(null, false, 0, 100).content())
                .noneMatch(c -> c.breachCaseId().equals(claimId));
        assertThat(fmQueue.execute(0, 100).content()).anyMatch(v -> v.claim().forceMajeureClaimId().equals(claimId));

        assertThat(guideOf(first, SELLER, "SELLER")).isEqualTo(" | ARBITRATOR DECISION");

        decide(first, claimId, ARBITRATOR, ForceMajeureDecision.APPROVED);

        assertThat(guideOf(first, BUYER, "BUYER")).as("an approval goes against the buyer")
                .isEqualTo("CONTEST | BUYER CONTEST_WINDOW");
        assertThat(guideOf(first, SELLER, "SELLER")).isEqualTo(" | BUYER CONTEST_WINDOW");
        BreachCase decided = breachCases.findById(claimId).orElseThrow();
        assertThat(decided.status()).isEqualTo(BreachCaseStatus.RESOLVED);
        assertThat(decided.finalBreachingRole()).isNull();
        assertThat(decided.contestStatus()).isEqualTo(ContestStatus.OPEN);
        assertThat(reload(first).status()).as("the decision waits for its window")
                .isEqualTo(MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW);
        assertThat(outbox("milestone.force_majeure_resolved")).isEmpty();

        closeWindow(decided);
        expireWindows.execute();

        Milestone settled = reload(first);
        assertThat(settled.status()).isEqualTo(MilestoneStatus.SETTLED);
        assertThat(settled.settlement().sellerAmount().wire()).isEqualTo("0.00");
        assertThat(settled.settlement().buyerRefundAmount().wire()).isEqualTo("902500000.00");
        List<JsonNode> resolved = outbox("milestone.force_majeure_resolved");
        assertThat(resolved).hasSize(1);
        FrozenSchemas.assertEvent("milestoneForceMajeureResolved", resolved.get(0));
        assertThat(resolved.get(0).at("/payload/decision").asText()).isEqualTo("APPROVED");
        List<JsonNode> finalized = outbox("remedy.finalized");
        assertThat(finalized).hasSize(1);
        FrozenSchemas.assertEvent("remedyFinalized", finalized.get(0));
        assertThat(finalized.get(0).at("/payload/finalBreachingRole").isNull()).isTrue();
        assertThat(finalized.get(0).at("/payload/reputationEligible").asBoolean()).isFalse();
        assertThat(finalized.get(0).at("/payload/remedyLegs/0/remedyType").asText()).isEqualTo("PAYMENT_REFUND");
        var view = detail.execute(id(), first.milestoneId(), SELLER, java.util.Set.of("SELLER"));
        assertThat(view.forceMajeureClaimsLeft()).isZero();
        assertThat(MilestoneDetailResponse.from(view).forceMajeure().decision()).isEqualTo("APPROVED");
    }

    @Test
    void aLateClaim_needsAReason_andIsMarkedLate() throws Exception {
        LocalDate longAgo = LocalDate.now(ICT).minusDays(60);
        assertThatThrownBy(() -> claim(first, longAgo, BigDecimal.ZERO, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("lateReason");
        assertThatThrownBy(() -> claim(first, LocalDate.now(ICT).plusDays(1), BigDecimal.ZERO, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("future");
        assertThatThrownBy(() -> claim(first, LocalDate.now(ICT), first.committedQuantity().add(BigDecimal.ONE), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("remainingQuantityKg");

        String claimId = claim(first, longAgo, BigDecimal.ZERO, "Mất điện, mất sóng sau bão");

        ForceMajeureClaim stored = fmClaims.findById(claimId).orElseThrow();
        assertThat(stored.late()).isTrue();
        assertThat(stored.lateReason()).isEqualTo("Mất điện, mất sóng sau bão");
        assertThat(stored.reportDeadline()).isAfter(longAgo);
    }

    @Test
    void aRejectionTheSellerContests_isDecidedAgainByAnotherArbitrator_andAPartialApprovalResumesTheMilestone()
            throws Exception {
        BigDecimal half = first.committedQuantity().divide(BigDecimal.valueOf(2));
        String claimId = claim(first, LocalDate.now(ICT), half, null);
        decide(first, claimId, ARBITRATOR, ForceMajeureDecision.REJECTED);

        assertThatThrownBy(() -> contest.contest(new BreachCaseCommands.Contest(id(), claimId, BUYER,
                UUID.randomUUID(), "Not me", List.of()))).isInstanceOf(UnauthorizedContractAccessException.class);
        assertThat(guideOf(first, SELLER, "SELLER")).isEqualTo("CONTEST | SELLER CONTEST_WINDOW");
        contest.contest(new BreachCaseCommands.Contest(id(), claimId, SELLER, UUID.randomUUID(),
                "The commune confirms the storm", List.of()));
        assertThat(guideOf(first, SELLER, "SELLER")).isEqualTo("ADD_CONTEST_EVIDENCE | ARBITRATOR DECISION");
        assertThat(breachCases.findById(claimId).orElseThrow().contestStatus()).isEqualTo(ContestStatus.CONTESTED);
        assertCode(() -> decide(first, claimId, ARBITRATOR, ForceMajeureDecision.APPROVED), "SAME_ARBITRATOR");

        decide(first, claimId, OTHER_ARBITRATOR, ForceMajeureDecision.APPROVED);

        Milestone resumed = reload(first);
        assertThat(resumed.status()).isEqualTo(MilestoneStatus.IN_PROGRESS);
        assertThat(resumed.deliverableQuantity()).isEqualByComparingTo(half);
        assertThat(resumed.forceMajeureDelayBusinessDays()).isBetween(0, 1);
        assertThat(outbox("milestone.force_majeure_resolved")).singleElement()
                .satisfies(e -> assertThat(e.at("/payload/decision").asText()).isEqualTo("APPROVED"));
        assertThat(outbox("remedy.finalized")).as("nothing moves on a partial approval").isEmpty();
        assertThat(fmClaims.findById(claimId).orElseThrow().appliedAt()).isNotNull();
        assertThat(ForceMajeureClaim.claimsLeft(fmClaims.findByMilestoneId(first.milestoneId()))).isZero();
    }

    @Test
    void aClaimHoldsTheNonDeliveryDecision_andARejectionLetsItRunOnWithItsWindowOpenAgain() throws Exception {
        overdue(first);
        BreachCaseView nonDelivery = report.execute(reportCommand(BUYER, SignerRole.SELLER, BreachReasonCode.NON_DELIVERY,
                List.of()));
        String claimId = claim(first, LocalDate.now(ICT), BigDecimal.ZERO, null);
        assertThat(fmClaims.findById(claimId).orElseThrow().heldBreachCaseId()).isEqualTo(nonDelivery.breachCaseId());

        closeWindow(nonDelivery);
        expireWindows.execute();
        assertThat(remedyDecisions.findByBreachCaseId(nonDelivery.breachCaseId()).orElseThrow().status())
                .as("held while the claim is decided").isEqualTo(RemedyStatus.PENDING_CONTEST);
        assertCode(() -> contest.contest(new BreachCaseCommands.Contest(id(), nonDelivery.breachCaseId(), SELLER,
                UUID.randomUUID(), "storm", List.of())), "FORCE_MAJEURE_PENDING");

        decide(first, claimId, ARBITRATOR, ForceMajeureDecision.REJECTED);
        closeWindow(breachCases.findById(claimId).orElseThrow());
        expireWindows.execute();

        assertThat(reload(first).status()).isEqualTo(MilestoneStatus.IN_PROGRESS);
        BreachCase released = breachCases.findById(nonDelivery.breachCaseId()).orElseThrow();
        assertThat(released.contestStatus()).isEqualTo(ContestStatus.OPEN);
        assertThat(released.contestDeadline()).as("2 business days again from the rejection").isAfter(Instant.now());
        assertThat(remedyDecisions.findByBreachCaseId(nonDelivery.breachCaseId()).orElseThrow().status())
                .isEqualTo(RemedyStatus.PENDING_CONTEST);

        closeWindow(released);
        expireWindows.execute();
        assertThat(remedyDecisions.findByBreachCaseId(nonDelivery.breachCaseId()).orElseThrow().status())
                .isEqualTo(RemedyStatus.FINALIZED);
        assertThat(reload(first).status()).isEqualTo(MilestoneStatus.SETTLED);
    }

    @Test
    void anApprovalSupersedesTheHeldNonDeliveryDecision() throws Exception {
        overdue(first);
        BreachCaseView nonDelivery = report.execute(reportCommand(BUYER, SignerRole.SELLER, BreachReasonCode.NON_DELIVERY,
                List.of()));
        String pendingId = remedyDecisions.findByBreachCaseId(nonDelivery.breachCaseId()).orElseThrow()
                .remedyDecisionId();
        String claimId = claim(first, LocalDate.now(ICT), BigDecimal.ZERO, null);
        assertCode(() -> resolve.execute(new BreachCaseCommands.Resolve(id(), nonDelivery.breachCaseId(), ARBITRATOR,
                UUID.randomUUID(), null, DecisionSource.ARBITRATOR, List.of())), "FORCE_MAJEURE_PENDING");

        decide(first, claimId, ARBITRATOR, ForceMajeureDecision.APPROVED);
        closeWindow(breachCases.findById(claimId).orElseThrow());
        expireWindows.execute();

        assertThat(jdbc.queryForObject("SELECT status FROM remedy_decision WHERE remedy_decision_id = ?",
                String.class, pendingId)).isEqualTo("SUPERSEDED");
        BreachCase superseded = breachCases.findById(nonDelivery.breachCaseId()).orElseThrow();
        assertThat(superseded.status()).isEqualTo(BreachCaseStatus.RESOLVED);
        assertThat(superseded.finalBreachingRole()).isNull();
        assertThat(superseded.undecided()).isFalse();
        List<JsonNode> finalized = outbox("remedy.finalized");
        assertThat(finalized).singleElement().satisfies(e -> {
            assertThat(e.at("/payload/finalBreachingRole").isNull()).isTrue();
            assertThat(e.at("/payload/penaltyEligible").asBoolean()).isFalse();
        });
        assertThat(reload(first).settlement().buyerRefundAmount().wire()).isEqualTo("902500000.00");
    }

    @Test
    void anUnfundedMilestone_endedByForceMajeure_isNeverFunded_andMovesNoMoney() throws Exception {
        String claimId = claim(second, LocalDate.now(ICT), BigDecimal.ZERO, null);
        decide(second, claimId, ARBITRATOR, ForceMajeureDecision.APPROVED);
        closeWindow(breachCases.findById(claimId).orElseThrow());
        expireWindows.execute();

        Milestone ended = reload(second);
        assertThat(ended.status()).isEqualTo(MilestoneStatus.SETTLED);
        assertThat(ended.settlement().buyerRefundAmount().wire()).isEqualTo("0.00");
        assertThat(ended.isFundingDue(LocalDate.now(ICT).plusYears(1))).isFalse();
        assertThat(milestones.findIdsDueForFunding(LocalDate.now(ICT).plusYears(1), 1000))
                .doesNotContain(second.milestoneId());
        assertThat(outbox("remedy.finalized")).isEmpty();
    }

    @Test
    void aTotalLossWaitsForAFundingLockInFlight() throws Exception {
        String claimId = claim(second, LocalDate.now(ICT), BigDecimal.ZERO, null);
        jdbc.update("UPDATE milestone SET funding_status = 'FUNDING_PENDING', effective_unit_price = 95000.00,"
                + " batch_amount = 902500000, funding_requested_at = ? WHERE milestone_id = ?",
                Timestamp.from(Instant.now()), second.milestoneId());
        decide(second, claimId, ARBITRATOR, ForceMajeureDecision.APPROVED);
        closeWindow(breachCases.findById(claimId).orElseThrow());
        expireWindows.execute();

        assertThat(reload(second).status()).isEqualTo(MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW);
        assertThat(fmClaims.findById(claimId).orElseThrow().appliedAt()).isNull();

        jdbc.update("UPDATE milestone SET funding_status = 'LOCKED', funding_locked_at = ? WHERE milestone_id = ?",
                Timestamp.from(Instant.now()), second.milestoneId());
        assertThat(applyFm.execute()).isEqualTo(1);

        assertThat(reload(second).status()).isEqualTo(MilestoneStatus.SETTLED);
        assertThat(reload(second).settlement().buyerRefundAmount().wire()).isEqualTo("902500000.00");
    }

    @Test
    void aClaimShownWithOtherFigures_isRefused() throws Exception {
        String photo = uploadReady(SELLER, first);
        var command = new ForceMajeureCommands.Claim(id(), first.milestoneId(), SELLER, UUID.randomUUID(),
                LocalDate.now(ICT), BigDecimal.ZERO, null, List.of(photo), "1.1",
                ForceMajeureConsent.claimHash(first.milestoneId(), LocalDate.now(ICT), BigDecimal.ONE, null,
                        List.of(photo)));
        assertCode(() -> claimFm.execute(command), "CONSENT_CONTENT_MISMATCH");
        assertThat(reload(first).status()).isEqualTo(MilestoneStatus.IN_PROGRESS);
        assertThatThrownBy(() -> claimFm.execute(new ForceMajeureCommands.Claim(id(), first.milestoneId(), BUYER,
                UUID.randomUUID(), LocalDate.now(ICT), BigDecimal.ZERO, null, List.of(photo), "1.1",
                command.presentedContentHash()))).isInstanceOf(UnauthorizedContractAccessException.class);
    }

    @Test
    void noClaimFromBuyerReceivedOn() throws Exception {
        receivedByTheBuyer(first, "9500");
        assertCode(() -> claim(first, LocalDate.now(ICT), BigDecimal.ZERO, null), "MILESTONE_ACTION_NOT_ALLOWED");
    }

    private static final java.time.ZoneId ICT = java.time.ZoneId.of("Asia/Ho_Chi_Minh");

    /** The seller claims with one fresh READY photo; returns the claim id. */
    private String claim(Milestone milestone, LocalDate known, BigDecimal remaining, String lateReason)
            throws Exception {
        String photo = uploadReady(SELLER, milestone);
        return claimFm.execute(new ForceMajeureCommands.Claim(id(), milestone.milestoneId(), SELLER,
                UUID.randomUUID(), known, remaining, lateReason, List.of(photo), "1.1",
                ForceMajeureConsent.claimHash(milestone.milestoneId(), known, remaining, lateReason, List.of(photo))));
    }

    private void decide(Milestone milestone, String claimId, String arbitrator, ForceMajeureDecision decision) {
        resolveFm.execute(new ForceMajeureCommands.Resolve(id(), milestone.milestoneId(), arbitrator,
                UUID.randomUUID(), decision, "1.1",
                ForceMajeureConsent.resolveHash(milestone.milestoneId(), claimId, decision)));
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
