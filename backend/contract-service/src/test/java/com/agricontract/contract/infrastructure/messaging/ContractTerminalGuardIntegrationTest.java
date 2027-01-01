package com.agricontract.contract.infrastructure.messaging;

import com.agricontract.contract.application.dto.OtpEmail;
import com.agricontract.contract.application.dto.SignChallengeView;
import com.agricontract.contract.application.dto.TerminationCommands;
import com.agricontract.contract.application.dto.UserInfo;
import com.agricontract.contract.application.exception.SignerNotEligibleException;
import com.agricontract.contract.application.port.OtpEmailPort;
import com.agricontract.contract.application.port.UserPort;
import com.agricontract.contract.application.service.OtpChallengeIssuer;
import com.agricontract.contract.application.service.SignerEligibility;
import com.agricontract.contract.application.service.TerminationConsent;
import com.agricontract.contract.infrastructure.persistence.termination.JdbcTerminationChallengeRepository;
import com.agricontract.contract.infrastructure.otp.OtpConfiguration;
import com.agricontract.contract.infrastructure.persistence.signature.JdbcOtpChallengeRepository;
import com.agricontract.contract.infrastructure.persistence.consent.JdbcConsentEvidenceRepository;
import java.util.Collections;
import java.util.Optional;
import com.agricontract.contract.infrastructure.persistence.breach.JdbcBreachCaseRepository;

import com.agricontract.contract.application.service.ReplacementGuard;

import com.agricontract.contract.application.service.ReplacementSigning;

import com.agricontract.contract.infrastructure.persistence.replacement.JdbcReplacementProposalRepository;

import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.goods;
import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.input;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import com.agricontract.contract.application.usecase.ExecuteTerminationUseCase;
import com.agricontract.contract.application.dto.RetryRemedyLegsCommand;
import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.application.exception.InvalidEventPayloadException;
import com.agricontract.contract.application.exception.TerminalCommitRefusedException;
import com.agricontract.contract.application.service.TerminationRecorder;
import com.agricontract.contract.application.usecase.CommitTerminalAfterLockClearedUseCase;
import com.agricontract.contract.application.usecase.MutualTerminationUseCases;
import com.agricontract.contract.application.usecase.RetryRemedyLegsUseCase;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.terms.ContractTemplateProfile;
import com.agricontract.contract.domain.model.terms.ContractTermsRules;
import com.agricontract.contract.domain.model.terms.ContractTermsSnapshot;
import com.agricontract.contract.domain.model.terms.TermsCanonicalizer;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.infrastructure.config.BusinessCalendarConfiguration;
import com.agricontract.contract.infrastructure.consent.ConsentConfiguration;
import com.agricontract.contract.infrastructure.contract.FrozenSchemas;
import com.agricontract.contract.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.contract.infrastructure.persistence.idempotency.JdbcIdempotencyStore;
import com.agricontract.contract.infrastructure.persistence.mapper.ContractMapper;
import com.agricontract.contract.infrastructure.persistence.milestone.JdbcMilestoneRepository;
import com.agricontract.contract.infrastructure.persistence.remedy.JdbcRemedyDecisionRepository;
import com.agricontract.contract.infrastructure.persistence.repository.ContractRepositoryImpl;
import com.agricontract.contract.infrastructure.persistence.termination.JdbcContractTerminationRepository;
import com.agricontract.contract.infrastructure.persistence.termination.JdbcMutualTerminationProposalRepository;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.breach.DecisionSource;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.remedy.RemedyFundType;
import com.agricontract.contract.domain.model.remedy.RemedyLeg;
import com.agricontract.contract.domain.model.remedy.RemedyStatus;
import com.agricontract.contract.domain.model.remedy.RemedyType;
import com.agricontract.contract.domain.model.termination.ContractTermination;
import com.agricontract.contract.domain.model.termination.MutualTerminationProposal;
import com.agricontract.contract.domain.model.termination.TerminationType;
import com.agricontract.contract.domain.model.terms.MilestoneTerm;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.infrastructure.persistence.signature.JdbcSignatureRepository;
import com.agricontract.contract.infrastructure.terms.ContractTermsConfiguration;
import com.agricontract.contract.infrastructure.terms.JcsTermsCanonicalizer;
import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.EventingAutoConfiguration;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * D93 and D105 on MySQL: mutual termination records its refunds before escrow clears the lock.
 * The matching clearance commits the terminal status. An operator can retry pending remedy legs.
 */
@DataJpaTest(properties = "agricontract.eventing.outbox.enabled=false")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration({JacksonAutoConfiguration.class, EventingAutoConfiguration.class})
@Import({com.agricontract.contract.infrastructure.persistence.history.JdbcContractMomentRepository.class, JdbcReplacementProposalRepository.class, ReplacementSigning.class, ReplacementGuard.class, JdbcBreachCaseRepository.class, SpringTransactionRunner.class, ContractLockClearedConsumer.class,
        CommitTerminalAfterLockClearedUseCase.class, RetryRemedyLegsUseCase.class, OutboxContractEventPublisher.class,
        JdbcIdempotencyStore.class, BusinessCalendarConfiguration.class, ContractRepositoryImpl.class,
        JdbcSignatureRepository.class, ContractMapper.class, JcsTermsCanonicalizer.class,
        ContractTermsConfiguration.class, ConsentConfiguration.class, JdbcRemedyDecisionRepository.class,
        JdbcContractTerminationRepository.class, JdbcMutualTerminationProposalRepository.class,
        MutualTerminationUseCases.class, ExecuteTerminationUseCase.class, TerminationRecorder.class, JdbcMilestoneRepository.class,
        TerminationConsent.class, SignerEligibility.class, OtpChallengeIssuer.class, OtpConfiguration.class,
        JdbcOtpChallengeRepository.class, JdbcConsentEvidenceRepository.class, JdbcTerminationChallengeRepository.class,
        ContractTerminalGuardIntegrationTest.FixedClockConfiguration.class})
@Testcontainers
class ContractTerminalGuardIntegrationTest {
    private static final String BUYER = "0b7e3b7a-1c1e-4c5e-9f0a-3d2b1a0c9e8f";
    private static final String SELLER = "5a4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a";
    private static final String OPERATOR = "9d8c7b6a-5f4e-4d3c-8b2a-1f0e9d8c7b6a";
    private static final String D = "6a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d";
    private static final String X = "0f1e2d3c-4b5a-4968-8776-655443322110";

    private static final Instant NOW = Instant.parse("2026-12-31T03:00:00Z");
    private static final String PROPOSAL_MAIL = "notification.mutual_termination_proposed_requested";

    @TestConfiguration
    static class FixedClockConfiguration {
        @Bean
        @Primary
        Clock terminationTestClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        static final List<OtpEmail> sent = Collections.synchronizedList(new ArrayList<>());

        @Bean
        UserPort userPort() {
            return userId -> Optional.of(new UserInfo(userId, "HTX", userId + "@x.test",
                    userId.equals(BUYER) ? "BUYER" : "SELLER", "VERIFIED", null, null, false, true));
        }

        @Bean
        OtpEmailPort otpEmailPort() {
            return sent::add;
        }
    }

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "root");
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired ContractLockClearedConsumer consumer;
    @Autowired RetryRemedyLegsUseCase retry;
    @Autowired ContractRepositoryImpl contracts;
    @Autowired TermsCanonicalizer canonicalizer;
    @Autowired ContractTermsRules rules;
    @Autowired ContractTemplateProfile template;
    @Autowired JdbcTemplate jdbc;
    @Autowired JdbcRemedyDecisionRepository remedyDecisions;
    @Autowired JdbcContractTerminationRepository terminations;
    @Autowired SpringTransactionRunner tx;
    @Autowired MutualTerminationUseCases mutual;
    @Autowired ExecuteTerminationUseCase breach;
    @Autowired JdbcMutualTerminationProposalRepository proposals;
    @Autowired JdbcMilestoneRepository milestones;

    private Contract contract;

    @BeforeEach
    void setUp() {
        FixedClockConfiguration.sent.clear();
        contract = offered();
        setStatus(ContractStatus.ACTIVE);
    }

    @Test
    void pendingDecisionAmongTheCleared_settlesTheContract_withOneContractSettled() throws Exception {
        awaitSettled(D);
        EventEnvelope cleared = lockCleared(List.of(X, D));

        consumer.onLockCleared(message(cleared));

        Contract settled = load();
        assertThat(settled.getStatus()).isEqualTo(ContractStatus.SETTLED);
        assertThat(settled.getSettledAt()).isNotNull();
        assertThat(settled.getPendingTerminalDecisionId()).as("kept as evidence").isEqualTo(D);
        List<JsonNode> events = outbox("contract.settled");
        assertThat(events).hasSize(1);
        FrozenSchemas.assertEvent("contractSettled", events.get(0));
        assertThat(events.get(0).at("/payload/buyerId").asText()).isEqualTo(BUYER);
        assertThat(events.get(0).at("/payload/sellerId").asText()).isEqualTo(SELLER);
        assertThat(events.get(0).get("causationId").asText()).isEqualTo(cleared.eventId().toString());
    }

    @Test
    void terminationForBreachCleared_carriesTheFaultAndItsBasis() throws Exception {
        String basis = UUID.randomUUID().toString();
        String breachCase = UUID.randomUUID().toString();
        List<String> ended = insertMilestones(true).stream().map(Milestone::milestoneId).toList();
        String decisionId = awaitBreachTermination(basis, breachCase, ended);
        tx.inTransaction(() -> remedyDecisions.insert(new RemedyDecision(UUID.randomUUID().toString(), id(), null,
                ended.get(0), RemedyStatus.FINALIZED, null, null, null, DecisionSource.SYSTEM, VndAmount.parse("0.00"),
                VndAmount.parse("0.00"), 0, List.of(new RemedyLeg(UUID.randomUUID().toString(),
                        RemedyType.PAYMENT_REFUND, RemedyFundType.MILESTONE_PAYMENT, SignerRole.BUYER,
                        VndAmount.parse("95000000.00"))), NOW, NOW)));

        consumer.onLockCleared(message(lockCleared(List.of(decisionId))));

        JsonNode event = outbox("contract.terminated").get(0);
        FrozenSchemas.assertEventWithPlanned("contractTerminated", event, "undeliveredQuantity");
        assertThat(event.at("/payload/terminationType").asText()).isEqualTo("TERMINATION_FOR_BREACH");
        assertThat(event.at("/payload/finalBreachingRole").asText()).isEqualTo("SELLER");
        assertThat(event.at("/payload/breachReasonCode").asText()).isEqualTo("QUALITY_BELOW_COMMITTED");
        assertThat(event.at("/payload/requestedBy").asText()).as("the injured party, never read as breaching")
                .isEqualTo("BUYER");
        assertThat(event.at("/payload/breachCaseId").asText()).isEqualTo(breachCase);
        JsonNode mail = outbox("notification.contract_terminated_requested").get(0);
        FrozenSchemas.assertCommand("contractTerminatedRequested", mail);
        assertThat(mail.at("/payload/remedyLegs")).as("an unfunded milestone adds no leg (#1076)")
                .extracting(leg -> leg.get("fundType").asText(), leg -> leg.get("amount").asText())
                .containsExactly(tuple("BUYER_DEPOSIT", "5000000.00"), tuple("MILESTONE_PAYMENT", "95000000.00"));
    }

    @Test
    void sameEventAgain_doesNothing_andANewEventOnASettledContractIsANoOp() throws Exception {
        awaitSettled(D);
        EventEnvelope cleared = lockCleared(List.of(D));
        consumer.onLockCleared(message(cleared));

        EventEnvelope later = lockCleared(List.of(D));
        consumer.onLockCleared(message(later));

        assertThat(load().getStatus()).isEqualTo(ContractStatus.SETTLED);
        assertThat(outbox("contract.settled")).hasSize(1);
        assertThat(claimed(later)).as("the new event is claimed and acked as NOT_ACTIVE").isTrue();
    }

    @Test
    void pendingDecisionNotCleared_orNothingPending_leavesTheContractActive() throws Exception {
        consumer.onLockCleared(message(lockCleared(List.of(D))));
        assertThat(load().getStatus()).as("nothing pending").isEqualTo(ContractStatus.ACTIVE);

        awaitSettled(D);
        consumer.onLockCleared(message(lockCleared(List.of(X))));

        Contract active = load();
        assertThat(active.getStatus()).as("D not cleared yet").isEqualTo(ContractStatus.ACTIVE);
        assertThat(active.getSettledAt()).isNull();
        assertThat(outbox("contract.settled")).isEmpty();
    }

    @Test
    void unknownContract_isRefused_andNotClaimed() {
        EventEnvelope cleared = envelope(payload(UUID.randomUUID().toString(), List.of(D)));

        assertThatThrownBy(() -> consumer.onLockCleared(message(cleared)))
                .isInstanceOf(TerminalCommitRefusedException.class);
        assertThat(claimed(cleared)).as("rolled back with the refusal").isFalse();
    }

    @Test
    void payloadOutsideTheSchema_isRefused_beforeAnything() {
        Map<String, Object> missing = payload(id(), List.of(D));
        missing.remove("clearedAt");
        Map<String, Object> extra = payload(id(), List.of(D));
        extra.put("remainingLock", "0.00");
        Map<String, Object> empty = payload(id(), List.of());
        Map<String, Object> badUuid = payload(id(), List.of("not-a-uuid"));
        Map<String, Object> duplicate = payload(id(), List.of(D, D.toUpperCase()));
        Map<String, Object> badContract = payload("contract-1", List.of(D));
        Map<String, Object> badDate = payload(id(), List.of(D));
        badDate.put("clearedAt", "yesterday");
        List<EventEnvelope> bad = new ArrayList<>();
        for (Map<String, Object> payload : List.of(missing, extra, empty, badUuid, duplicate, badContract, badDate)) {
            bad.add(envelope(payload));
        }
        bad.add(new EventEnvelope(UUID.randomUUID(), "escrow.contract_lock_cleared", 1, Instant.now(),
                "bank-service", id(), id(), null, null, payload(id(), List.of(D))));
        for (EventEnvelope envelope : bad) {
            assertThatThrownBy(() -> consumer.onLockCleared(message(envelope)))
                    .as(envelope.payload().toString()).isInstanceOf(InvalidEventPayloadException.class);
            assertThat(claimed(envelope)).isFalse();
        }
        assertThat(load().getStatus()).isEqualTo(ContractStatus.ACTIVE);
    }

    @Test
    void operatorRetry_writesOneRetryRequest_andAReplayWritesNothing() throws Exception {
        UUID key = UUID.randomUUID();

        retry.execute(new RetryRemedyLegsCommand(id(), OPERATOR, key));
        retry.execute(new RetryRemedyLegsCommand(id(), OPERATOR, key));

        List<JsonNode> requests = outbox("contract.remedy_retry_requested");
        assertThat(requests).hasSize(1);
        FrozenSchemas.assertEvent("contractRemedyRetryRequested", requests.get(0));
        assertThat(requests.get(0).at("/payload/operatorUserId").asText()).isEqualTo(OPERATOR);
        assertThat(load().getStatus()).as("a retry changes nothing on the contract").isEqualTo(ContractStatus.ACTIVE);
    }

    @Test
    void retry_onAnUnknownContract_is404_andOnAContractNotActive_is409() {
        assertThatThrownBy(() -> retry.execute(new RetryRemedyLegsCommand(UUID.randomUUID().toString(), OPERATOR,
                UUID.randomUUID()))).isInstanceOf(ContractNotFoundException.class);

        setStatus(ContractStatus.SIGNED);
        assertThatThrownBy(() -> retry.execute(new RetryRemedyLegsCommand(id(), OPERATOR, UUID.randomUUID())))
                .isInstanceOf(ContractConflictException.class)
                .hasFieldOrPropertyWithValue("code", ContractConflictException.REMEDY_RETRY_NOT_ALLOWED);
        assertThat(outbox("contract.remedy_retry_requested")).isEmpty();
    }

    @Test
    void proposalUsesVietnamBusinessDays_andNotifiesTheCounterpartyOnce() throws Exception {
        TerminationCommands.ProposeMutual propose = proposal(BUYER);

        mutual.propose(propose);
        mutual.propose(propose);
        mutual.propose(proposal(BUYER));

        // Friday 1 January is a holiday, followed by the weekend. The deadline is Wednesday night in Vietnam.
        Instant deadline = Instant.parse("2027-01-06T16:59:59.999Z");
        assertThat(proposals.findByContractId(id())).singleElement().satisfies(proposal -> {
            assertThat(proposal.proposedBy()).isEqualTo(SignerRole.BUYER);
            assertThat(proposal.proposalNumber()).isEqualTo(1);
            assertThat(proposal.proposedAt()).isEqualTo(NOW);
            assertThat(proposal.expiresAt()).isEqualTo(deadline);
            assertThat(proposal.confirmedAt()).isNull();
        });
        List<JsonNode> mails = outbox(PROPOSAL_MAIL);
        assertThat(mails).hasSize(1);
        FrozenSchemas.assertCommand("mutualTerminationProposedRequested", mails.get(0));
        JsonNode payload = mails.get(0).get("payload");
        assertThat(payload.get("recipients").findValuesAsText("userId")).containsExactly(SELLER);
        assertThat(payload.get("expiresAt").asText()).isEqualTo(deadline.toString());
        assertThat(consents("PROPOSE_MUTUAL_TERMINATION")).as("one consent for the one proposal")
                .containsExactly(BUYER);

        assertThat(load().getPendingTerminalDecisionId()).isNull();
    }

    @Test
    void mutualConfirmationReturnsFunds_andOnlyTheContractDecisionCanCompleteTermination() throws Exception {
        List<Milestone> planned = insertMilestones(true);
        String fundedId = planned.get(0).milestoneId();
        List<String> abandonedIds = planned.stream().map(Milestone::milestoneId).toList();

        mutual.propose(proposal(BUYER));
        SignChallengeView challenge = initiateConfirm(SELLER);
        assertThat(FixedClockConfiguration.sent).singleElement().satisfies(mail -> {
            assertThat(mail.purpose()).isEqualTo("CONFIRM_MUTUAL_TERMINATION");
            assertThat(mail.recipientUserId()).isEqualTo(SELLER);
        });
        assertThat(load().getPendingTerminalDecisionId()).as("the code alone ends nothing").isNull();
        TerminationCommands.ConfirmMutual confirm = confirmation(SELLER, challenge, codeOf(challenge));
        mutual.confirm(confirm);
        mutual.confirm(confirm);
        assertThat(consents("CONFIRM_MUTUAL_TERMINATION")).containsExactly(SELLER);

        Contract waiting = load();
        String decisionId = waiting.getPendingTerminalDecisionId();
        assertThat(waiting.getStatus()).isEqualTo(ContractStatus.ACTIVE);
        assertThat(waiting.getPendingTerminalStatus()).isEqualTo(ContractStatus.TERMINATED);
        assertThat(proposals.findByContractId(id())).extracting(MutualTerminationProposal::confirmedAt)
                .containsExactly(NOW);
        assertThat(terminations.findByRemedyDecisionId(decisionId)).hasValueSatisfying(termination -> {
            assertThat(termination.terminationType()).isEqualTo(TerminationType.MUTUAL_TERMINATION);
            assertThat(termination.affectedMilestoneIds()).containsExactlyElementsOf(abandonedIds);
        });

        RemedyDecision depositReturn = remedyDecisions.findById(decisionId).orElseThrow();
        assertThat(depositReturn.status()).isEqualTo(RemedyStatus.FINALIZED);
        assertThat(depositReturn.finalBreachingRole()).isNull();
        assertThat(depositReturn.legs()).extracting(RemedyLeg::remedyType, RemedyLeg::fundType, RemedyLeg::role,
                leg -> leg.amount().wire()).containsExactlyInAnyOrder(
                tuple(RemedyType.PAYMENT_REFUND, RemedyFundType.BUYER_DEPOSIT, SignerRole.BUYER, "11877375.00"),
                tuple(RemedyType.PAYMENT_SETTLEMENT, RemedyFundType.SELLER_DEPOSIT, SignerRole.SELLER, "7126425.00"));

        RemedyDecision batchRefund = remedyDecisions.findCurrentByMilestoneId(fundedId).orElseThrow();
        assertThat(batchRefund.legs()).extracting(RemedyLeg::remedyType, RemedyLeg::fundType, RemedyLeg::role,
                leg -> leg.amount().wire()).containsExactly(
                tuple(RemedyType.PAYMENT_REFUND, RemedyFundType.MILESTONE_PAYMENT, SignerRole.BUYER, "95000000.00"));
        assertThat(remedyDecisions.findCurrentByMilestoneId(planned.get(1).milestoneId())).isEmpty();

        List<JsonNode> events = outbox("remedy.finalized");
        assertThat(events).extracting(event -> event.at("/payload/remedyDecisionId").asText())
                .containsExactly(batchRefund.remedyDecisionId(), decisionId);
        for (JsonNode event : events) {
            FrozenSchemas.assertEvent("remedyFinalized", event);
            JsonNode payload = event.get("payload");
            assertThat(payload.get("decisionSource").asText()).isEqualTo("MUTUAL");
            assertThat(payload.get("penaltyEligible").asBoolean()).isFalse();
            assertThat(payload.get("reputationEligible").asBoolean()).isFalse();
        }
        List<JsonNode> notices = outbox("notification.remedy_finalized_requested");
        assertThat(notices).hasSize(1);
        FrozenSchemas.assertCommand("remedyFinalizedRequested", notices.get(0));
        assertThat(notices.get(0).at("/payload/remedyDecisionId").asText()).isEqualTo(decisionId);
        assertThat(notices.get(0).at("/payload/recipients").findValuesAsText("role")).containsExactly("BUYER", "SELLER");

        consumer.onLockCleared(message(lockCleared(List.of(batchRefund.remedyDecisionId()))));
        assertThat(load().getStatus()).isEqualTo(ContractStatus.ACTIVE);
        assertThat(outbox("contract.terminated")).isEmpty();

        EventEnvelope cleared = lockCleared(List.of(batchRefund.remedyDecisionId(), decisionId));
        consumer.onLockCleared(message(cleared));

        assertThat(load().getStatus()).isEqualTo(ContractStatus.TERMINATED);
        assertThat(outbox("contract.settled")).isEmpty();
        List<JsonNode> terminated = outbox("contract.terminated");
        assertThat(terminated).hasSize(1);
        JsonNode event = terminated.getFirst();
        FrozenSchemas.assertEventWithPlanned("contractTerminated", event, "undeliveredQuantity");
        assertThat(event.get("causationId").asText()).isEqualTo(cleared.eventId().toString());
        assertThat(event.at("/payload/terminationType").asText()).isEqualTo("MUTUAL_TERMINATION");
        assertThat(event.at("/payload/requestedBy").asText()).isEqualTo("SELLER");
        assertThat(event.at("/payload/finalBreachingRole").isNull()).isTrue();
        assertThat(event.at("/payload/breachReasonCode").isNull()).isTrue();
        assertThat(event.at("/payload/remedyDecisionId").asText()).isEqualTo(decisionId);
        assertThat(event.at("/payload/affectedMilestoneIds")).extracting(JsonNode::asText)
                .containsExactlyElementsOf(abandonedIds);
        assertThat(event.at("/payload/undeliveredQuantity").decimalValue()).isEqualByComparingTo(totalQuantity());

        List<JsonNode> mails = outbox("notification.contract_terminated_requested");
        assertThat(mails).hasSize(1);
        JsonNode mail = mails.getFirst();
        FrozenSchemas.assertCommand("contractTerminatedRequested", mail);
        assertThat(mail.at("/payload/recipients").findValuesAsText("role")).containsExactly("BUYER", "SELLER");
        assertThat(mail.at("/payload/remedyLegs")).as("the deposits, then the batch of the funded milestone (#1076)")
                .extracting(leg -> leg.get("fundType").asText(), leg -> leg.get("role").asText(),
                        leg -> leg.get("amount").asText())
                .containsExactly(tuple("BUYER_DEPOSIT", "BUYER", "11877375.00"),
                        tuple("SELLER_DEPOSIT", "SELLER", "7126425.00"),
                        tuple("MILESTONE_PAYMENT", "BUYER", "95000000.00"));
    }

    @Test
    void confirmationRechecksFunding_andTheSameKeyCanBeRetriedAfterTheLockArrives() {
        mutual.propose(proposal(BUYER));
        SignChallengeView challenge = initiateConfirm(SELLER);
        Milestone funding = insertMilestones(false).get(0);
        TerminationCommands.ConfirmMutual confirm = confirmation(SELLER, challenge, codeOf(challenge));

        assertThatThrownBy(() -> mutual.confirm(confirm))
                .isInstanceOf(ContractConflictException.class)
                .hasFieldOrPropertyWithValue("code", ContractConflictException.DELIVERY_IN_PROGRESS);
        assertThat(proposals.findByContractId(id())).singleElement()
                .satisfies(proposal -> assertThat(proposal.confirmedAt()).isNull());
        assertThat(load().getPendingTerminalDecisionId()).isNull();
        assertThat(outbox("remedy.finalized")).isEmpty();

        tx.inTransaction(() -> {
            Milestone locked = milestones.findByIdForUpdate(funding.milestoneId()).orElseThrow();
            locked.recordFunded(NOW, 0);
            milestones.update(locked);
        });

        mutual.confirm(confirm);
        assertThat(load().getPendingTerminalStatus()).isEqualTo(ContractStatus.TERMINATED);
        assertThat(outbox("remedy.finalized")).hasSize(2);
    }

    @Test
    void onlyInjuredPartyCanExecuteFinalDecision_andReplaysDoNotDuplicateMoney() throws Exception {
        List<Milestone> planned = insertMilestones(true);
        String basisId = UUID.randomUUID().toString();
        RemedyDecision basis = new RemedyDecision(basisId, id(), null, null, RemedyStatus.FINALIZED,
                SignerRole.SELLER, BreachReasonCode.LATE_DELIVERY, null, DecisionSource.SYSTEM,
                VndAmount.parse("0.00"), VndAmount.parse("0.00"), 0, List.of(), NOW, NOW);
        tx.inTransaction(() -> remedyDecisions.insert(basis));
        assertThatThrownBy(() -> breach.initiate(initiateExecute(SELLER, basisId, UUID.randomUUID())))
                .isInstanceOf(com.agricontract.contract.domain.exception.UnauthorizedContractAccessException.class);
        assertThat(FixedClockConfiguration.sent).isEmpty();
        TerminationCommands.InitiateExecute initiate = initiateExecute(BUYER, basisId, UUID.randomUUID());
        SignChallengeView challenge = breach.initiate(initiate);
        assertThat(breach.initiate(initiate)).as("a replay is the same code").isEqualTo(challenge);
        assertThat(FixedClockConfiguration.sent).extracting(OtpEmail::purpose).containsExactly("TERMINATE_FOR_BREACH");
        var command = new TerminationCommands.Execute(id(), BUYER, UUID.randomUUID(), basisId, null,
                new TerminationCommands.Code(challenge.otpId(), codeOf(challenge), NOW));
        breach.execute(command);
        breach.execute(command);
        assertThat(consents("TERMINATE_FOR_BREACH")).containsExactly(BUYER);
        Contract pending = load();
        String decisionId = pending.getPendingTerminalDecisionId();
        assertThat(pending.getStatus()).isEqualTo(ContractStatus.ACTIVE);
        var decision = remedyDecisions.findById(decisionId).orElseThrow();
        assertThat(decision.finalBreachingRole()).isEqualTo(SignerRole.SELLER);
        assertThat(decision.penaltyAmount().value()).isPositive();
        assertThat(terminations.findByRemedyDecisionId(decisionId).orElseThrow().attributionDecisionId())
                .isEqualTo(basisId);
        assertThat(remedyDecisions.findCurrentByMilestoneId(planned.getFirst().milestoneId()).orElseThrow().buyerRefund())
                .isEqualTo(planned.getFirst().batchAmount());
        assertThat(outbox("remedy.finalized")).hasSize(2);
        consumer.onLockCleared(message(lockCleared(List.of(decisionId))));
        assertThat(load().getStatus()).isEqualTo(ContractStatus.TERMINATED);
    }

    /** D125 option C: a final SIDE_SELLING fault moves no money, so the batch is still locked when the buyer leaves. */
    @Test
    void aFaultWithoutMoneyOnAFundedMilestone_stillRefundsItsBatch_andReturnsItsStock() throws Exception {
        Milestone funded = insertMilestones(true).getFirst();
        String basisId = UUID.randomUUID().toString();
        tx.inTransaction(() -> remedyDecisions.insert(new RemedyDecision(basisId, id(), null, funded.milestoneId(),
                RemedyStatus.FINALIZED, SignerRole.SELLER, BreachReasonCode.SIDE_SELLING, null,
                DecisionSource.ARBITRATOR, VndAmount.parse("0.00"), VndAmount.parse("0.00"), 0, List.of(),
                NOW.minusSeconds(60), NOW.minusSeconds(60))));

        SignChallengeView challenge = breach.initiate(initiateExecute(BUYER, basisId, UUID.randomUUID()));
        breach.execute(new TerminationCommands.Execute(id(), BUYER, UUID.randomUUID(), basisId, null,
                new TerminationCommands.Code(challenge.otpId(), codeOf(challenge), NOW)));

        RemedyDecision refund = remedyDecisions.findCurrentByMilestoneId(funded.milestoneId()).orElseThrow();
        assertThat(refund.buyerRefund()).isEqualTo(funded.batchAmount());
        assertThat(remedyDecisions.adjudicatedMilestones(id())).as("its money moved now")
                .containsExactly(funded.milestoneId());

        consumer.onLockCleared(message(lockCleared(List.of(refund.remedyDecisionId(),
                load().getPendingTerminalDecisionId()))));
        JsonNode event = outbox("contract.terminated").getFirst();
        FrozenSchemas.assertEventWithPlanned("contractTerminated", event, "undeliveredQuantity");
        assertThat(event.at("/payload/affectedMilestoneIds")).extracting(JsonNode::asText)
                .contains(funded.milestoneId());
        assertThat(event.at("/payload/undeliveredQuantity").decimalValue()).isEqualByComparingTo(totalQuantity());
    }

    /** D137: every refusal below leaves the contract running and the same Idempotency-Key usable. */
    @Test
    void confirmingNeedsTheRightCode_aFreshLogin_andTheStatementInForce() {
        mutual.propose(proposal(BUYER));
        assertConflict(ContractConflictException.CONSENT_STATEMENT_OUTDATED, () -> mutual.initiateConfirm(
                new TerminationCommands.InitiateConfirmMutual(id(), SELLER, UUID.randomUUID(),
                        new TerminationCommands.Consent("0.9", signedHash()), NOW)));
        assertConflict(ContractConflictException.PRESENTED_CONTENT_STALE, () -> mutual.initiateConfirm(
                new TerminationCommands.InitiateConfirmMutual(id(), SELLER, UUID.randomUUID(),
                        new TerminationCommands.Consent("1.0", "a".repeat(64)), NOW)));
        assertThatThrownBy(() -> mutual.initiateConfirm(new TerminationCommands.InitiateConfirmMutual(id(), SELLER,
                UUID.randomUUID(), consent(), NOW.minusSeconds(301))))
                .isInstanceOfSatisfying(SignerNotEligibleException.class, e ->
                        assertThat(e.getCode()).isEqualTo(SignerNotEligibleException.STEP_UP_REQUIRED));
        assertConflict(ContractConflictException.MUTUAL_PROPOSAL_CONFLICT, () -> initiateConfirm(BUYER));
        assertThat(FixedClockConfiguration.sent).as("nothing was mailed").isEmpty();
        assertThat(consents("CONFIRM_MUTUAL_TERMINATION")).isEmpty();

        SignChallengeView challenge = initiateConfirm(SELLER);
        String code = codeOf(challenge);
        String wrong = code.equals("000000") ? "000001" : "000000";
        TerminationCommands.ConfirmMutual right = confirmation(SELLER, challenge, code);
        assertConflict("OTP_INVALID", () -> mutual.confirm(new TerminationCommands.ConfirmMutual(id(), SELLER,
                right.idempotencyKey(), new TerminationCommands.Code(challenge.otpId(), wrong, NOW))));
        assertThat(jdbc.queryForObject("SELECT attempt_count FROM signature_otp WHERE otp_id = ?", Integer.class,
                challenge.otpId().toString())).as("counted and committed").isEqualTo(1);
        assertThatThrownBy(() -> mutual.confirm(confirmation(BUYER, challenge, code)))
                .isInstanceOf(com.agricontract.contract.domain.exception.UnauthorizedContractAccessException.class);
        assertThat(load().getPendingTerminalDecisionId()).isNull();

        mutual.confirm(right);
        assertThat(load().getPendingTerminalStatus()).isEqualTo(ContractStatus.TERMINATED);
    }

    @Test
    void aCodeOnlyEndsTheContractOnTheDecisionItWasSentFor() {
        insertMilestones(true);
        String first = fault();
        String second = fault();
        SignChallengeView challenge = breach.initiate(initiateExecute(BUYER, first, UUID.randomUUID()));
        TerminationCommands.Code code = new TerminationCommands.Code(challenge.otpId(), codeOf(challenge), NOW);

        assertConflict("OTP_CHALLENGE_NOT_FOUND", () -> breach.execute(new TerminationCommands.Execute(id(), BUYER,
                UUID.randomUUID(), second, null, code)));
        assertConflict("OTP_CHALLENGE_NOT_FOUND", () -> mutual.confirm(new TerminationCommands.ConfirmMutual(id(),
                BUYER, UUID.randomUUID(), code)));
        assertThat(load().getPendingTerminalDecisionId()).isNull();

        breach.execute(new TerminationCommands.Execute(id(), BUYER, UUID.randomUUID(), first, null, code));
        assertThat(load().getPendingTerminalStatus()).isEqualTo(ContractStatus.TERMINATED);
    }

    private static void assertConflict(String code, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ContractConflictException.class, e ->
                assertThat(e.getCode()).isEqualTo(code));
    }

    /** A final contract-level fault of the seller. */
    private String fault() {
        String decisionId = UUID.randomUUID().toString();
        tx.inTransaction(() -> remedyDecisions.insert(new RemedyDecision(decisionId, id(), null, null,
                RemedyStatus.FINALIZED, SignerRole.SELLER, BreachReasonCode.LATE_DELIVERY, null, DecisionSource.SYSTEM,
                VndAmount.parse("0.00"), VndAmount.parse("0.00"), 0, List.of(), NOW, NOW)));
        return decisionId;
    }

    private TerminationCommands.ProposeMutual proposal(String userId) {
        return new TerminationCommands.ProposeMutual(id(), userId, UUID.randomUUID(), consent());
    }

    private SignChallengeView initiateConfirm(String userId) {
        return mutual.initiateConfirm(new TerminationCommands.InitiateConfirmMutual(id(), userId, UUID.randomUUID(),
                consent(), NOW));
    }

    private TerminationCommands.ConfirmMutual confirmation(String userId, SignChallengeView challenge, String code) {
        return new TerminationCommands.ConfirmMutual(id(), userId, UUID.randomUUID(),
                new TerminationCommands.Code(challenge.otpId(), code, NOW));
    }

    private TerminationCommands.InitiateExecute initiateExecute(String userId, String decisionId, UUID key) {
        return new TerminationCommands.InitiateExecute(id(), userId, key, decisionId, null, consent(), NOW);
    }

    private TerminationCommands.Consent consent() {
        return new TerminationCommands.Consent("1.0", signedHash());
    }

    private String signedHash() {
        return load().getCoffeeTerms().signedContentHash();
    }

    private static String codeOf(SignChallengeView challenge) {
        return FixedClockConfiguration.sent.stream().filter(m -> m.requestId().equals(challenge.otpId().toString()))
                .findFirst().orElseThrow().otpCode();
    }

    /** Who gave this consent on the contract, in order. */
    private List<String> consents(String action) {
        return jdbc.queryForList("SELECT actor_user_id FROM consent_evidence WHERE action_type = ? AND subject_id = ?",
                String.class, action, id());
    }

    private static BigDecimal totalQuantity() {
        return input().milestoneSchedule().stream().map(MilestoneTerm::committedQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<Milestone> insertMilestones(boolean lockFirst) {
        List<Milestone> planned = input().milestoneSchedule().stream()
                .map(term -> Milestone.plan(UUID.randomUUID().toString(), id(), term,
                        term.expectedDeliveryDate().minusDays(10)))
                .toList();
        Milestone first = planned.get(0);
        first.requestFunding(input().agreedPrice(), NOW);
        if (lockFirst) {
            first.recordFunded(NOW, 0);
        }
        tx.inTransaction(() -> milestones.insertAll(planned));
        return planned;
    }

    private void awaitSettled(String decisionId) {
        Contract active = load();
        active.awaitTerminal(decisionId, ContractStatus.SETTLED);
        contracts.save(active);
    }

    /** A contract-level decision returning the buyer deposit, its termination record, and the contract waiting. */
    private String awaitBreachTermination(String basis, String breachCase, List<String> ended) {
        String decisionId = UUID.randomUUID().toString();
        RemedyDecision decision = new RemedyDecision(decisionId, id(), null, null, RemedyStatus.FINALIZED,
                SignerRole.SELLER, BreachReasonCode.QUALITY_BELOW_COMMITTED, null, DecisionSource.INSPECTOR_L1_5,
                VndAmount.parse("0.00"), VndAmount.parse("0.00"), 1,
                List.of(new RemedyLeg(UUID.randomUUID().toString(), RemedyType.PAYMENT_REFUND,
                        RemedyFundType.BUYER_DEPOSIT, SignerRole.BUYER, VndAmount.parse("5000000.00"))),
                NOW, NOW);
        ContractTermination termination = new ContractTermination(decisionId, id(), TerminationType.TERMINATION_FOR_BREACH,
                SignerRole.BUYER, basis, breachCase, ended, NOW);
        tx.inTransaction(() -> {
            remedyDecisions.insert(decision);
            terminations.insert(termination);
            Contract active = load();
            active.awaitTerminal(decisionId, ContractStatus.TERMINATED);
            contracts.save(active);
            return null;
        });
        return decisionId;
    }

    private EventEnvelope lockCleared(List<String> decisionIds) {
        return envelope(payload(id(), decisionIds));
    }

    private Map<String, Object> payload(String contractId, List<String> decisionIds) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("contractId", contractId);
        payload.put("remedyDecisionIds", decisionIds);
        payload.put("clearedAt", Instant.now().toString());
        return payload;
    }

    private EventEnvelope envelope(Map<String, Object> payload) {
        return new EventEnvelope(UUID.randomUUID(), "escrow.contract_lock_cleared", 1, Instant.now(),
                "escrow-service", id(), id(), UUID.randomUUID().toString(), null, payload);
    }

    private static Message message(EventEnvelope envelope) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        return new Message(new EventEnvelopeCodec().toJson(envelope).getBytes(), properties);
    }

    private List<JsonNode> outbox(String eventType) {
        return jdbc.queryForList("SELECT envelope FROM event_outbox WHERE event_type = ?"
                        + " AND JSON_UNQUOTE(JSON_EXTRACT(envelope, '$.payload.contractId')) = ? ORDER BY id", String.class, eventType, id()).stream()
                .map(json -> {
                    try {
                        return new ObjectMapper().readTree(json);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }).toList();
    }

    private boolean claimed(EventEnvelope envelope) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM processed_event WHERE consumer_name = ? AND event_id = ?",
                Integer.class, ContractLockClearedConsumer.CONSUMER_NAME, envelope.eventId().toString()) == 1;
    }

    private String id() {
        return contract.getContractId().value();
    }

    private void setStatus(ContractStatus status) {
        jdbc.update("UPDATE contracts SET status = ? WHERE contract_id = ?", status.name(), id());
    }

    private Contract load() {
        return contracts.findById(contract.getContractId()).orElseThrow();
    }

    private Contract offered() {
        CanonicalTerms terms = CanonicalTerms.of(ContractTermsSnapshot.assemble(input(), goods(), template, rules),
                canonicalizer);
        Contract offered = Contract.offerCoffee(new ContractId(UUID.randomUUID().toString()),
                goods().listingId().toString(), BUYER, SELLER, "HTX Mua", "HTX Bán", "buyer@example.com",
                "seller@example.com", terms);
        contracts.save(offered);
        return offered;
    }
}
