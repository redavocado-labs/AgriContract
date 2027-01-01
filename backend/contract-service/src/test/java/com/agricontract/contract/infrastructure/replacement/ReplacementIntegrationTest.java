package com.agricontract.contract.infrastructure.replacement;

import com.agricontract.contract.application.service.TerminationConsent;
import com.agricontract.contract.application.service.OtpChallengeIssuer;
import com.agricontract.contract.infrastructure.otp.OtpConfiguration;
import com.agricontract.contract.infrastructure.persistence.consent.JdbcConsentEvidenceRepository;
import com.agricontract.contract.infrastructure.persistence.termination.JdbcTerminationChallengeRepository;
import com.agricontract.contract.application.port.OtpEmailPort;
import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.goods;
import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.input;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.agricontract.contract.application.dto.ListingReservation;
import com.agricontract.contract.application.dto.ListingResponse;
import com.agricontract.contract.application.dto.TerminationCommands;
import com.agricontract.contract.application.dto.ReplacementCommand;
import com.agricontract.contract.application.dto.UserInfo;
import com.agricontract.contract.application.port.ListingPort;
import com.agricontract.contract.application.port.UserPort;
import com.agricontract.contract.application.service.ReplacementGuard;
import com.agricontract.contract.application.service.ReplacementSigning;
import com.agricontract.contract.application.service.ReservationCompensation;
import com.agricontract.contract.application.service.SignerEligibility;
import com.agricontract.contract.application.service.TerminationRecorder;
import com.agricontract.contract.application.usecase.CommitTerminalAfterLockClearedUseCase;
import com.agricontract.contract.application.usecase.ExpireReplacementDraftsUseCase;
import com.agricontract.contract.application.usecase.MutualTerminationUseCases;
import com.agricontract.contract.application.usecase.ReplacementUseCases;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.remedy.RemedyFundType;
import com.agricontract.contract.domain.model.remedy.RemedyLeg;
import com.agricontract.contract.domain.model.remedy.RemedyType;
import com.agricontract.contract.domain.model.replacement.ReplacementProposal;
import com.agricontract.contract.domain.model.termination.TerminationType;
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
import com.agricontract.contract.infrastructure.messaging.ContractLockClearedConsumer;
import com.agricontract.contract.infrastructure.messaging.OutboxContractEventPublisher;
import com.agricontract.contract.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.contract.infrastructure.persistence.breach.JdbcBreachCaseRepository;
import com.agricontract.contract.infrastructure.persistence.idempotency.JdbcIdempotencyStore;
import com.agricontract.contract.infrastructure.persistence.mapper.ContractMapper;
import com.agricontract.contract.infrastructure.persistence.milestone.JdbcMilestoneRepository;
import com.agricontract.contract.infrastructure.persistence.remedy.JdbcRemedyDecisionRepository;
import com.agricontract.contract.infrastructure.persistence.replacement.JdbcReplacementProposalRepository;
import com.agricontract.contract.infrastructure.persistence.repository.ContractRepositoryImpl;
import com.agricontract.contract.infrastructure.persistence.signature.JdbcOtpChallengeRepository;
import com.agricontract.contract.infrastructure.persistence.signature.JdbcSignatureRepository;
import com.agricontract.contract.infrastructure.persistence.termination.JdbcContractTerminationRepository;
import com.agricontract.contract.infrastructure.persistence.termination.JdbcMutualTerminationProposalRepository;
import com.agricontract.contract.infrastructure.terms.ContractTermsConfiguration;
import com.agricontract.contract.infrastructure.terms.JcsTermsCanonicalizer;
import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.EventingAutoConfiguration;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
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
 * D128 on MySQL, matrix 11l and 11p: the replacement draft is an ordinary offer that does not touch the old contract
 * until its second signature; the old contract is refunded with no fault, SUPERSEDED only once escrow clears the lock,
 * and only then the replacement gets contract.signed. A lapsed draft is withdrawn and the old contract stays ACTIVE.
 */
@DataJpaTest(properties = "agricontract.eventing.outbox.enabled=false")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration({JacksonAutoConfiguration.class, EventingAutoConfiguration.class})
@Import({com.agricontract.contract.infrastructure.persistence.history.JdbcContractMomentRepository.class, SpringTransactionRunner.class, ContractLockClearedConsumer.class, CommitTerminalAfterLockClearedUseCase.class,
        OutboxContractEventPublisher.class, JdbcIdempotencyStore.class, BusinessCalendarConfiguration.class,
        ContractRepositoryImpl.class, JdbcSignatureRepository.class, JdbcOtpChallengeRepository.class,
        ContractMapper.class, JcsTermsCanonicalizer.class, ContractTermsConfiguration.class, ConsentConfiguration.class,
        JdbcRemedyDecisionRepository.class, JdbcContractTerminationRepository.class,
        JdbcMutualTerminationProposalRepository.class, MutualTerminationUseCases.class, TerminationRecorder.class,
        TerminationConsent.class, OtpChallengeIssuer.class, OtpConfiguration.class, JdbcConsentEvidenceRepository.class,
        JdbcTerminationChallengeRepository.class,
        JdbcMilestoneRepository.class, JdbcBreachCaseRepository.class, JdbcReplacementProposalRepository.class,
        ReplacementGuard.class, ReplacementSigning.class, ReplacementUseCases.class, SignerEligibility.class,
        ReservationCompensation.class, ExpireReplacementDraftsUseCase.class,
        ReplacementIntegrationTest.Fixtures.class})
@Testcontainers
class ReplacementIntegrationTest {
    private static final String BUYER = "0b7e3b7a-1c1e-4c5e-9f0a-3d2b1a0c9e8f";
    private static final String SELLER = "5a4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a";
    private static final String TOKEN = "listing-version-7";
    private static final Instant NOW = Instant.parse("2026-12-31T03:00:00Z");

    @TestConfiguration
    static class Fixtures {
        @Bean
        @Primary
        Clock replacementTestClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        @Bean
        ListingPort listingPort() {
            return mock(ListingPort.class);
        }

        @Bean
        UserPort userPort() {
            return mock(UserPort.class);
        }

        @Bean
        OtpEmailPort otpEmailPort() {
            return mock(OtpEmailPort.class);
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

    @Autowired ReplacementUseCases replacements;
    @Autowired ReplacementSigning signing;
    @Autowired ExpireReplacementDraftsUseCase expiry;
    @Autowired MutualTerminationUseCases mutual;
    @Autowired ContractLockClearedConsumer consumer;
    @Autowired ContractRepositoryImpl contracts;
    @Autowired JdbcReplacementProposalRepository proposals;
    @Autowired JdbcRemedyDecisionRepository remedyDecisions;
    @Autowired JdbcContractTerminationRepository terminations;
    @Autowired JdbcMilestoneRepository milestones;
    @Autowired SpringTransactionRunner tx;
    @Autowired TermsCanonicalizer canonicalizer;
    @Autowired ContractTermsRules rules;
    @Autowired ContractTemplateProfile template;
    @Autowired JdbcTemplate jdbc;
    @Autowired ListingPort listingPort;
    @Autowired UserPort userPort;

    private Contract old;
    private List<Milestone> planned;

    @BeforeEach
    void setUp() {
        reset(listingPort, userPort);
        old = activeContract();
        planned = insertMilestones();
        String listingId = goods().listingId().toString();
        when(listingPort.getListing(listingId)).thenReturn(new ListingResponse(listingId, SELLER, "p", "Cà phê",
                "KG", new BigDecimal("10000"), new BigDecimal("5000"), "95000.00", "PARTIALLY_COMMITTED", TOKEN));
        when(listingPort.contractSnapshot(listingId, TOKEN)).thenReturn(goods());
        when(listingPort.reserve(anyString(), eq(listingId), any(), eq(TOKEN))).thenAnswer(call ->
                new ListingReservation(call.getArgument(0), listingId, call.getArgument(2), "RESERVED",
                        new BigDecimal("2499.5")));
        when(userPort.findUser(BUYER)).thenReturn(Optional.of(user(BUYER, "HTX Mua", "buyer@example.com")));
        when(userPort.findUser(SELLER)).thenReturn(Optional.of(user(SELLER, "HTX Bán", "seller@example.com")));
    }

    @Test
    void proposal_createsAnOrdinaryDraft_andLeavesTheOldContractActiveWithNoMoney() throws Exception {
        ReplacementCommand propose = proposeBy(SELLER);
        ReplacementUseCases.Result first = replacements.propose(propose);
        ReplacementUseCases.Result again = replacements.propose(propose);

        String draftId = first.draft().contractId();
        assertThat(again.replayed()).isTrue();
        assertThat(again.draft().contractId()).isEqualTo(draftId);
        assertThat(first.draft().replacement().replacesContractId()).as("#942: the 201 carries the link").isEqualTo(id());
        assertThat(again.draft().replacement().replacesContractId()).as("and so does a replay").isEqualTo(id());
        verify(listingPort).reserve(eq(draftId), anyString(), eq(new BigDecimal("2500.5")), eq(TOKEN));
        Contract draft = contracts.findById(new ContractId(draftId)).orElseThrow();
        assertThat(draft.getStatus()).isEqualTo(ContractStatus.OFFERED);
        assertThat(draft.getReplacesContractId()).isEqualTo(id());
        assertThat(draft.getBuyerId()).isEqualTo(BUYER);
        assertThat(draft.getSellerId()).isEqualTo(SELLER);
        assertThat(proposals.findByContractId(id())).singleElement().satisfies(p -> {
            assertThat(p.proposedBy()).isEqualTo(SignerRole.SELLER);
            assertThat(p.proposalNumber()).isEqualTo(1);
            assertThat(p.expiresAt()).as("3 Vietnam business days: 01/01 is a holiday, then the weekend")
                    .isEqualTo(Instant.parse("2027-01-06T16:59:59.999Z"));
        });
        JsonNode created = outbox("contract.created", draftId).getFirst();
        FrozenSchemas.assertEvent("contractCreated", created);
        List<JsonNode> mails = outbox("notification.mutual_replacement_proposed_requested", id());
        assertThat(mails).as("#826: one mail, the replay sends none").hasSize(1);
        FrozenSchemas.assertCommand("mutualReplacementProposedRequested", mails.getFirst());
        JsonNode mail = mails.getFirst().get("payload");
        assertThat(mail.get("recipients").findValuesAsText("userId")).as("the other party only").containsExactly(BUYER);
        assertThat(mail.at("/recipients/0/role").asText()).isEqualTo("BUYER");
        assertThat(mail.get("proposedBy").asText()).isEqualTo("SELLER");
        assertThat(mail.get("expiresAt").asText()).isEqualTo("2027-01-06T16:59:59.999Z");

        assertThat(load(id()).getStatus()).isEqualTo(ContractStatus.ACTIVE);
        assertThat(load(id()).getSupersededByContractId()).isNull();
        assertThat(outbox("remedy.finalized", id())).isEmpty();

        assertThatThrownBy(() -> replacements.propose(proposeBy(BUYER)))
                .isInstanceOfSatisfying(ContractConflictException.class, e ->
                        assertThat(e.getCode()).isEqualTo(ContractConflictException.MUTUAL_PROPOSAL_CONFLICT));
        assertThatThrownBy(() -> mutual.propose(new TerminationCommands.ProposeMutual(id(), BUYER,
                UUID.randomUUID(), new TerminationCommands.Consent("1.0", "a".repeat(64)))))
                .as("no mutual termination beside an open replacement")
                .isInstanceOfSatisfying(ContractConflictException.class, e ->
                        assertThat(e.getCode()).isEqualTo(ContractConflictException.MUTUAL_PROPOSAL_CONFLICT));
        assertThatThrownBy(() -> draft.reviseCoffeeTerms(BUYER, draft.getCoffeeTerms()))
                .as("a replacement draft is not negotiated")
                .isInstanceOfSatisfying(ContractConflictException.class, e ->
                        assertThat(e.getCode()).isEqualTo(ContractConflictException.NOT_NEGOTIABLE));
    }

    @Test
    void onlyTheOtherPartyConfirms_andSigningOpensOnlyThen() {
        String draftId = replacements.propose(proposeBy(BUYER)).draft().contractId();
        assertThat(outbox("notification.mutual_replacement_proposed_requested", id())).singleElement()
                .satisfies(mail -> assertThat(mail.at("/payload/recipients").findValuesAsText("userId"))
                        .containsExactly(SELLER));
        Contract draft = load(draftId);
        assertThatThrownBy(() -> signing.requireSignable(draft, NOW))
                .isInstanceOfSatisfying(ContractConflictException.class, e ->
                        assertThat(e.getCode()).isEqualTo(ContractConflictException.NOT_SIGNABLE));
        assertThatThrownBy(() -> replacements.confirm(confirmBy(BUYER)))
                .isInstanceOfSatisfying(ContractConflictException.class, e ->
                        assertThat(e.getCode()).isEqualTo(ContractConflictException.MUTUAL_PROPOSAL_CONFLICT));

        replacements.confirm(confirmBy(SELLER));
        replacements.confirm(confirmBy(SELLER));

        assertThat(proposals.findByReplacementContractId(draftId)).get()
                .extracting(ReplacementProposal::confirmedAt).isEqualTo(NOW);
        signing.requireSignable(draft, NOW);
        assertThat(load(id()).getStatus()).isEqualTo(ContractStatus.ACTIVE);
    }

    @Test
    void aMilestoneInDelivery_refusesTheProposalBeforeAnyReservation_andTheCommitAfterConfirm() {
        setMilestoneStatus(planned.get(0), "FORCE_MAJEURE_PENDING_REVIEW");
        assertThatThrownBy(() -> replacements.propose(proposeBy(SELLER)))
                .isInstanceOfSatisfying(ContractConflictException.class, e ->
                        assertThat(e.getCode()).isEqualTo(ContractConflictException.DELIVERY_IN_PROGRESS));
        verify(listingPort, never()).reserve(anyString(), anyString(), any(), anyString());

        setMilestoneStatus(planned.get(0), planned.get(0).status().name());
        String draftId = replacements.propose(proposeBy(SELLER)).draft().contractId();
        replacements.confirm(confirmBy(BUYER));
        setMilestoneStatus(planned.get(0), "FORCE_MAJEURE_PENDING_REVIEW");

        Contract draft = load(draftId);
        assertThatThrownBy(() -> tx.inTransaction(() -> signing.lockReplaceable(draft, NOW)))
                .as("the second signature re-checks the old contract (11p a)")
                .isInstanceOfSatisfying(ContractConflictException.class, e ->
                        assertThat(e.getCode()).isEqualTo(ContractConflictException.DELIVERY_IN_PROGRESS));
        assertThat(load(id()).getStatus()).isEqualTo(ContractStatus.ACTIVE);
        assertThat(outbox("remedy.finalized", id())).isEmpty();
    }

    @Test
    void secondSignature_refundsTheOldContract_andTheReplacementLocksOnlyAfterSuperseded() throws Exception {
        String draftId = replacements.propose(proposeBy(SELLER)).draft().contractId();
        replacements.confirm(confirmBy(BUYER));

        commit(draftId);

        Contract waiting = load(id());
        assertThat(waiting.getStatus()).isEqualTo(ContractStatus.SUPERSEDE_REFUND_PENDING);
        assertThat(waiting.getSupersededByContractId()).isEqualTo(draftId);
        assertThat(waiting.getPendingTerminalStatus()).isEqualTo(ContractStatus.SUPERSEDED);
        String decisionId = waiting.getPendingTerminalDecisionId();
        RemedyDecision deposits = remedyDecisions.findById(decisionId).orElseThrow();
        assertThat(deposits.finalBreachingRole()).isNull();
        assertThat(deposits.penaltyAmount().wire()).isEqualTo("0.00");
        assertThat(deposits.legs()).extracting(RemedyLeg::fundType, RemedyLeg::role)
                .containsExactlyInAnyOrder(tuple(RemedyFundType.BUYER_DEPOSIT, SignerRole.BUYER),
                        tuple(RemedyFundType.SELLER_DEPOSIT, SignerRole.SELLER));
        RemedyDecision batch = remedyDecisions.findCurrentByMilestoneId(planned.get(0).milestoneId()).orElseThrow();
        assertThat(batch.legs()).extracting(RemedyLeg::remedyType, RemedyLeg::fundType, RemedyLeg::role)
                .containsExactly(tuple(RemedyType.PAYMENT_REFUND, RemedyFundType.MILESTONE_PAYMENT, SignerRole.BUYER));
        assertThat(terminations.findByRemedyDecisionId(decisionId)).get()
                .extracting(t -> t.terminationType()).isEqualTo(TerminationType.MUTUAL_REPLACEMENT);
        for (JsonNode event : outbox("remedy.finalized", id())) {
            FrozenSchemas.assertEvent("remedyFinalized", event);
            assertThat(event.at("/payload/decisionSource").asText()).isEqualTo("MUTUAL");
            assertThat(event.at("/payload/reputationEligible").asBoolean()).isFalse();
        }
        assertThat(proposals.findByReplacementContractId(draftId)).get()
                .extracting(ReplacementProposal::closedAt).isEqualTo(NOW);
        assertThat(outbox("contract.signed", draftId)).as("no lock on the replacement yet").isEmpty();

        consumer.onLockCleared(message(lockCleared(List.of(batch.remedyDecisionId()))));
        assertThat(load(id()).getStatus()).as("a refund still pending holds it (11p b)")
                .isEqualTo(ContractStatus.SUPERSEDE_REFUND_PENDING);
        assertThat(outbox("contract.signed", draftId)).isEmpty();

        consumer.onLockCleared(message(lockCleared(List.of(batch.remedyDecisionId(), decisionId))));

        assertThat(load(id()).getStatus()).isEqualTo(ContractStatus.SUPERSEDED);
        JsonNode terminated = outbox("contract.terminated", id()).getFirst();
        FrozenSchemas.assertEventWithPlanned("contractTerminated", terminated, "undeliveredQuantity");
        assertThat(terminated.at("/payload/terminationType").asText()).isEqualTo("MUTUAL_REPLACEMENT");
        assertThat(terminated.at("/payload/supersededByContractId").asText()).isEqualTo(draftId);
        assertThat(terminated.at("/payload/undeliveredQuantity").decimalValue()).isPositive();
        assertThat(terminated.at("/payload/finalBreachingRole").isNull()).isTrue();
        JsonNode mail = outbox("notification.contract_terminated_requested", id()).getFirst();
        FrozenSchemas.assertCommand("contractTerminatedRequested", mail);
        assertThat(mail.at("/payload/remedyLegs")).as("the refunded batch is in the mail too (#1076)")
                .extracting(leg -> leg.get("remedyLegId").asText()).containsExactlyElementsOf(
                        Stream.concat(deposits.legs().stream(), batch.legs().stream()).map(RemedyLeg::remedyLegId)
                                .toList());
        JsonNode signed = outbox("contract.signed", draftId).getFirst();
        FrozenSchemas.assertEvent("contractSigned", signed);
    }

    @Test
    void aLapsedDraft_isWithdrawnBySystem_andTheOldContractStaysActive() throws Exception {
        String draftId = replacements.propose(proposeBy(SELLER)).draft().contractId();
        jdbc.update("UPDATE contract_replacement_proposal SET expires_at = ?, proposed_at = ?"
                + " WHERE replacement_contract_id = ?", Timestamp.from(NOW), Timestamp.from(NOW.minusSeconds(60)),
                draftId);
        assertThatThrownBy(() -> signing.requireSignable(load(draftId), NOW))
                .isInstanceOf(ContractConflictException.class);

        assertThat(expiry.execute()).isEqualTo(1);
        assertThat(expiry.execute()).isZero();

        assertThat(load(draftId).getStatus()).isEqualTo(ContractStatus.WITHDRAWN);
        FrozenSchemas.assertEvent("contractWithdrawn", outbox("contract.withdrawn", draftId).getFirst());
        JsonNode terminated = outbox("contract.terminated", draftId).getFirst();
        FrozenSchemas.assertEventWithPlanned("contractTerminated", terminated, "undeliveredQuantity");
        assertThat(terminated.at("/payload/terminationType").asText()).isEqualTo("WITHDRAW_OFFER");
        assertThat(terminated.at("/payload/requestedBy").asText()).isEqualTo("SYSTEM");
        assertThat(load(id()).getStatus()).isEqualTo(ContractStatus.ACTIVE);
        assertThat(outbox("remedy.finalized", id())).isEmpty();

        String second = replacements.propose(proposeBy(SELLER)).draft().contractId();
        assertThat(proposals.findByReplacementContractId(second)).get()
                .extracting(ReplacementProposal::proposalNumber).isEqualTo(2);
    }

    private void commit(String draftId) {
        tx.inTransaction(() -> {
            Contract draft = contracts.findByIdForUpdate(new ContractId(draftId)).orElseThrow();
            Contract locked = signing.lockReplaceable(draft, NOW);
            signing.commit(draft, locked, SignerRole.BUYER, NOW);
            return null;
        });
        // What the second signature leaves behind on the draft (VerifyOtpAndSignUseCase).
        jdbc.update("UPDATE contracts SET status = 'SIGNED' WHERE contract_id = ?", draftId);
    }

    private ReplacementCommand proposeBy(String userId) {
        return new ReplacementCommand(id(), userId, UUID.randomUUID(), goods().listingId().toString(), input());
    }

    private ReplacementCommand confirmBy(String userId) {
        return ReplacementCommand.confirm(id(), userId, UUID.randomUUID());
    }

    private static UserInfo user(String id, String org, String email) {
        return new UserInfo(id, org, email, "BUYER", "VERIFIED", null, null, false, true);
    }

    private List<Milestone> insertMilestones() {
        List<Milestone> all = input().milestoneSchedule().stream()
                .map(term -> Milestone.plan(UUID.randomUUID().toString(), id(), term,
                        term.expectedDeliveryDate().minusDays(10)))
                .toList();
        Milestone first = all.get(0);
        first.requestFunding(input().agreedPrice(), NOW);
        first.recordFunded(NOW, 0);
        tx.inTransaction(() -> milestones.insertAll(all));
        return all;
    }

    private void setMilestoneStatus(Milestone milestone, String status) {
        jdbc.update("UPDATE milestone SET status = ? WHERE milestone_id = ?", status, milestone.milestoneId());
    }

    private EventEnvelope lockCleared(List<String> decisionIds) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("contractId", id());
        payload.put("remedyDecisionIds", decisionIds);
        payload.put("clearedAt", Instant.now().toString());
        return new EventEnvelope(UUID.randomUUID(), "escrow.contract_lock_cleared", 1, Instant.now(),
                "escrow-service", id(), id(), UUID.randomUUID().toString(), null, payload);
    }

    private static Message message(EventEnvelope envelope) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        return new Message(new EventEnvelopeCodec().toJson(envelope).getBytes(), properties);
    }

    private List<JsonNode> outbox(String eventType, String contractId) {
        return jdbc.queryForList("SELECT envelope FROM event_outbox WHERE event_type = ?"
                        + " AND JSON_UNQUOTE(JSON_EXTRACT(envelope, '$.payload.contractId')) = ? ORDER BY id",
                String.class, eventType, contractId).stream().map(json -> {
                    try {
                        return new ObjectMapper().readTree(json);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }).toList();
    }

    private String id() {
        return old.getContractId().value();
    }

    private Contract load(String contractId) {
        return contracts.findById(new ContractId(contractId)).orElseThrow();
    }

    private Contract activeContract() {
        CanonicalTerms terms = CanonicalTerms.of(ContractTermsSnapshot.assemble(input(), goods(), template, rules),
                canonicalizer);
        Contract offered = Contract.offerCoffee(new ContractId(UUID.randomUUID().toString()),
                goods().listingId().toString(), BUYER, SELLER, "HTX Mua", "HTX Bán", "buyer@example.com",
                "seller@example.com", terms);
        contracts.save(offered);
        jdbc.update("UPDATE contracts SET status = 'ACTIVE' WHERE contract_id = ?", offered.getContractId().value());
        return offered;
    }
}
