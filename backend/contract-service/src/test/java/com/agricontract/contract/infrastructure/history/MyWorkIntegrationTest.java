package com.agricontract.contract.infrastructure.history;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.CoffeeContractView;
import com.agricontract.contract.application.dto.ContractOverview.Action;
import com.agricontract.contract.application.dto.ContractOverview.EndReason;
import com.agricontract.contract.application.dto.ContractPageView;
import com.agricontract.contract.application.dto.ContractReadViews.FileKind;
import com.agricontract.contract.application.dto.ListingResponse;
import com.agricontract.contract.application.dto.MilestoneGuideViews.StepType;
import com.agricontract.contract.application.dto.MilestoneGuideViews.WaitingOn;
import com.agricontract.contract.application.dto.MyWorkViews.DisputeRow;
import com.agricontract.contract.application.dto.MyWorkViews.MilestoneRow;
import com.agricontract.contract.application.dto.MyWorkViews.Tasks;
import com.agricontract.contract.application.exception.ListingNotFoundException;
import com.agricontract.contract.application.exception.ListingServiceUnavailableException;
import com.agricontract.contract.application.port.ListingPort;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.MilestoneFunding;
import com.agricontract.contract.application.usecase.GetContractUseCase;
import com.agricontract.contract.application.usecase.ListContractsUseCase;
import com.agricontract.contract.application.usecase.ListMyContractTasksUseCase;
import com.agricontract.contract.application.usecase.ListMyDisputesUseCase;
import com.agricontract.contract.application.usecase.ListMyFilesUseCase;
import com.agricontract.contract.application.usecase.ListMyMilestonesUseCase;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.breach.BreachRequester;
import com.agricontract.contract.domain.model.breach.BreachSeverity;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.history.ContractMoment;
import com.agricontract.contract.domain.model.milestone.EvidenceScanStatus;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneEvidenceFile;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.terms.ContractTemplateProfile;
import com.agricontract.contract.domain.model.terms.ContractTermsRules;
import com.agricontract.contract.domain.model.terms.ContractTermsSnapshot;
import com.agricontract.contract.domain.model.terms.TermsCanonicalizer;
import com.agricontract.contract.domain.model.termination.MutualTerminationProposal;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ContractFilter;
import com.agricontract.contract.domain.repository.PageQuery;
import com.agricontract.contract.infrastructure.config.BusinessCalendarConfiguration;
import com.agricontract.contract.infrastructure.consent.ConsentConfiguration;
import com.agricontract.contract.infrastructure.contract.FrozenSchemas;
import com.agricontract.contract.infrastructure.messaging.OutboxContractEventPublisher;
import com.agricontract.contract.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.contract.infrastructure.persistence.breach.JdbcBreachCaseRepository;
import com.agricontract.contract.infrastructure.persistence.history.JdbcContractMomentRepository;
import com.agricontract.contract.infrastructure.persistence.history.JdbcMyWorkReader;
import com.agricontract.contract.infrastructure.persistence.mapper.ContractMapper;
import com.agricontract.contract.infrastructure.persistence.milestone.JdbcMilestoneEvidenceRepository;
import com.agricontract.contract.infrastructure.persistence.repository.ContractRepositoryImpl;
import com.agricontract.contract.infrastructure.terms.ContractTermsConfiguration;
import com.agricontract.contract.infrastructure.terms.JcsTermsCanonicalizer;
import com.agricontract.contract.infrastructure.web.dto.ContractPageResponse;
import com.agricontract.contract.infrastructure.web.dto.MyWorkResponses;
import com.agricontract.eventing.EventingAutoConfiguration;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.goods;
import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.input;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The lists across a party's contracts and the new ContractResponse fields (#1051) on real MySQL. */
@DataJpaTest(properties = "agricontract.eventing.outbox.enabled=false")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration({JacksonAutoConfiguration.class, EventingAutoConfiguration.class})
@Import({ContractViewWiring.class, SpringTransactionRunner.class, BusinessCalendarConfiguration.class,
        ContractRepositoryImpl.class, ContractMapper.class, JcsTermsCanonicalizer.class,
        ContractTermsConfiguration.class, ConsentConfiguration.class, OutboxContractEventPublisher.class, JdbcMilestoneEvidenceRepository.class,
        MilestoneFunding.class, JdbcMyWorkReader.class, ListContractsUseCase.class, ListMyContractTasksUseCase.class,
        ListMyMilestonesUseCase.class, ListMyDisputesUseCase.class, ListMyFilesUseCase.class})
@Testcontainers
class MyWorkIntegrationTest {
    private static final LocalDate TODAY = LocalDate.now(VietnamBusinessDays.ICT);

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "root");
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired ListMyContractTasksUseCase tasks;
    @Autowired ListMyMilestonesUseCase myMilestones;
    @Autowired ListMyDisputesUseCase disputes;
    @Autowired ListMyFilesUseCase files;
    @Autowired ListContractsUseCase list;
    @Autowired GetContractUseCase get;
    @Autowired ContractRepositoryImpl contracts;
    @Autowired JdbcBreachCaseRepository breachCases;
    @Autowired JdbcContractMomentRepository moments;
    @Autowired JdbcMilestoneEvidenceRepository evidence;
    @Autowired com.agricontract.contract.domain.repository.MutualTerminationProposalRepository terminations;
    @Autowired MilestoneFunding funding;
    @Autowired TransactionRunner transactions;
    @Autowired TermsCanonicalizer canonicalizer;
    @Autowired ContractTermsRules rules;
    @Autowired ContractTemplateProfile template;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @MockBean ListingPort listings;

    private String buyer;
    private String seller;
    private String id;
    private Milestone first;
    private Milestone second;

    /** New parties for every test, so each sees only its own contracts. */
    @BeforeEach
    void offer() {
        buyer = UUID.randomUUID().toString();
        seller = UUID.randomUUID().toString();
        id = offered();
    }

    @Test
    void anOffer_waitsForBothSignatures_thenOnlyForTheOther() throws Exception {
        Tasks mine = tasks.execute(buyer);
        assertThat(mine.tasks()).singleElement().satisfies(t -> {
            assertThat(t.type() + " " + t.contractId()).isEqualTo("SIGN " + id);
            assertThat(t.milestoneId()).isNull();
            assertThat(t.counterpartyOrgName()).isEqualTo("HTX Bán");
        });
        assertThat(mine.counts().awaitingSignature()).isEqualTo(1);
        FrozenSchemas.assertApiSchema("openapi/golden-flow-api.yaml", "MyContractTasks",
                json.valueToTree(MyWorkResponses.Tasks.from(mine)));
        CoffeeContractView view = read(buyer);
        assertThat(view.overview().availableActions()).containsExactly(Action.EDIT_TERMS, Action.SIGN, Action.WITHDRAW);
        assertThat(view.overview().nextStep().waitingOn()).isEqualTo(WaitingOn.BOTH);
        assertThat(view.overview().total().wire()).isEqualTo("237547500.00");
        assertThat(view.overview().createdAt()).isNotNull();

        sign(SignerRole.BUYER, view.signedContentHash());

        assertThat(tasks.execute(buyer).tasks()).isEmpty();
        assertThat(types(seller)).containsExactly("SIGN");
        view = read(buyer);
        assertThat(view.overview().availableActions()).containsExactly(Action.WITHDRAW);
        assertThat(view.overview().nextStep().waitingOn()).isEqualTo(WaitingOn.SELLER);
        assertThat(view.overview().signedBy()).singleElement()
                .satisfies(s -> assertThat(s.role()).isEqualTo(SignerRole.BUYER));
    }

    @Test
    void aRunningContract_asksTheSellerToWeigh_andShowsTheBuyerWhatIsComing() {
        activate();
        jdbc.update("UPDATE milestone SET funding_scheduled_date = ?, expected_delivery_date = ?, grace_days = 0"
                + " WHERE milestone_id = ?", TODAY.minusDays(3), TODAY.plusDays(3), first.milestoneId());
        jdbc.update("UPDATE milestone SET funding_scheduled_date = ? WHERE milestone_id = ?", TODAY.plusDays(5),
                second.milestoneId());

        assertThat(types(seller)).containsExactly("WEIGH");
        assertThat(types(buyer)).isEmpty();
        assertThat(tasks.execute(buyer).upcoming()).extracting(u -> u.type() + " " + u.milestoneId())
                .containsExactly("DELIVERY " + first.milestoneId(), "FUNDING " + second.milestoneId());
        assertThat(tasks.execute(seller).upcoming()).as("the delivery is already the seller's task")
                .extracting(u -> u.type().name()).containsExactly("FUNDING");
        assertThat(tasks.execute(UUID.randomUUID().toString()).tasks()).isEmpty();
        assertThat(read(seller).overview().nextStep()).satisfies(s -> {
            assertThat(s.type()).isEqualTo(StepType.WEIGH);
            assertThat(s.milestoneId()).isEqualTo(first.milestoneId());
        });
        assertThat(read(seller).overview().availableActions())
                .containsExactly(Action.PROPOSE_TERMINATION, Action.PROPOSE_REPLACEMENT);
    }

    @Test
    void anOpenTerminationProposal_isATaskOfTheOtherPartyOnly() {
        activate();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        transactions.inTransaction(() -> terminations.insert(new MutualTerminationProposal(UUID.randomUUID().toString(),
                id, SignerRole.SELLER, now, now.plus(3, ChronoUnit.DAYS), 1, null)));

        assertThat(types(buyer)).containsExactly("CONFIRM_TERMINATION");
        assertThat(types(seller)).containsExactly("WEIGH");
        assertThat(read(buyer).overview().availableActions()).containsExactly(Action.CONFIRM_TERMINATION);
        assertThat(read(seller).overview().nextStep().type()).isEqualTo(StepType.CONFIRM_TERMINATION);
    }

    /** D188, D189. */
    @Test
    void aDecisionAgainstMe_isAContestTask_untilTheWindowCloses() throws Exception {
        activate();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant deadline = now.plus(2, ChronoUnit.DAYS);
        BreachCase decided = BreachCase.decidedBySystem(UUID.randomUUID().toString(), id, first.milestoneId(),
                BreachRequester.BUYER, SignerRole.SELLER, BreachReasonCode.NON_DELIVERY, BreachSeverity.MINOR,
                List.of(), List.of("deadline passed"), now, deadline);
        store(decided);

        assertThat(tasks.execute(seller).tasks()).filteredOn(t -> t.type().name().equals("CONTEST")).singleElement()
                .satisfies(t -> assertThat(t.dueAt()).isEqualTo(deadline));
        assertThat(types(buyer)).doesNotContain("CONTEST");
        assertThat(tasks.execute(buyer).counts().inDispute()).isEqualTo(1);
        DisputeRow row = onlyDispute(seller, true);
        assertThat(row.status() + " " + row.againstMe() + " " + row.dueAt()).isEqualTo("CONTEST_WINDOW true " + deadline);
        assertThat(row.amountAtStake().wire()).isEqualTo("95000000.00");
        assertThat(onlyDispute(buyer, null).againstMe()).isFalse();
        FrozenSchemas.assertApiSchema("openapi/golden-flow-api.yaml", "MyDisputeRow",
                json.valueToTree(MyWorkResponses.DisputeRow.from(row)));

        jdbc.update("UPDATE breach_case SET contest_status = 'EXPIRED' WHERE breach_case_id = ?",
                decided.breachCaseId());

        assertThat(types(seller)).doesNotContain("CONTEST");
        assertThat(disputes.execute(seller, true, 0, 20).content()).isEmpty();
        assertThat(onlyDispute(seller, false).status().name()).isEqualTo("RESOLVED");
        assertThat(tasks.execute(buyer).counts().inDispute()).isZero();
    }

    /** A reputation-only case decided after the contract ended: the command still takes the contest. */
    @Test
    void aDecisionAfterTheContractEnded_isStillAContestTask() {
        activate();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        store(BreachCase.decidedBySystem(UUID.randomUUID().toString(), id, first.milestoneId(), BreachRequester.BUYER,
                SignerRole.SELLER, BreachReasonCode.LATE_DELIVERY, BreachSeverity.MINOR, List.of(), List.of("late"), now,
                now.plus(2, ChronoUnit.DAYS)));
        jdbc.update("UPDATE contracts SET status = 'SETTLED' WHERE contract_id = ?", id);

        assertThat(types(seller)).containsExactly("CONTEST");
        assertThat(types(buyer)).isEmpty();
        assertThat(tasks.execute(seller).upcoming()).isEmpty();
        assertThat(tasks.execute(seller).counts().inDispute()).isEqualTo(1);
        assertThat(read(seller).overview().nextStep()).isNull();
        assertThat(read(seller).milestones()).hasSize(2);

        jdbc.update("UPDATE breach_case SET contest_status = 'EXPIRED' WHERE contract_id = ?", id);
        assertThat(tasks.execute(seller).tasks()).isEmpty();
    }

    @Test
    void reading_neverWritesTheContract() {
        activate();
        String before = jdbc.queryForObject("SELECT CONCAT(version, ' ', updated_at) FROM contracts WHERE"
                + " contract_id = ?", String.class, id);
        tasks.execute(buyer);
        list.execute(mine(), PageQuery.of(0, 20));
        read(buyer);
        assertThat(jdbc.queryForObject("SELECT CONCAT(version, ' ', updated_at) FROM contracts WHERE contract_id = ?",
                String.class, id)).isEqualTo(before);
    }

    @Test
    void theDisputes_openFirst_thenNewest_andAnUndecidedReportPointsAtWhoWasReported() {
        activate();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        BreachCase reported = BreachCase.reportedByParty(UUID.randomUUID().toString(), id, first.milestoneId(),
                BreachRequester.SELLER, SignerRole.BUYER, BreachReasonCode.FAILURE_TO_RECEIVE, BreachSeverity.MINOR,
                List.of(), now.minusSeconds(60));
        transactions.inTransaction(() -> breachCases.insert(reported));
        transactions.inTransaction(() -> breachCases.insert(BreachCase.claimedForceMajeure(
                UUID.randomUUID().toString(), id, second.milestoneId(), List.of(), now.minusSeconds(30))));
        store(BreachCase.decidedBySystem(UUID.randomUUID().toString(), id, first.milestoneId(), BreachRequester.BUYER,
                SignerRole.SELLER, BreachReasonCode.NON_DELIVERY, BreachSeverity.MINOR, List.of(), List.of(), now,
                now.plusSeconds(60)));
        jdbc.update("UPDATE breach_case SET contest_status = 'EXPIRED' WHERE contract_id = ? AND breach_reason_code ="
                + " 'NON_DELIVERY'", id);

        assertThat(disputes.execute(buyer, null, 0, 20).content())
                .extracting(d -> d.kind() + " " + d.status() + " " + d.againstMe()).containsExactly(
                        "FORCE_MAJEURE DECISION false", "BREACH_CASE DECISION true", "BREACH_CASE RESOLVED false");
        var secondPage = disputes.execute(buyer, null, 1, 2);
        assertThat(secondPage.content()).hasSize(1);
        assertThat(secondPage.totalElements()).isEqualTo(3);
        assertThat(disputes.execute(UUID.randomUUID().toString(), null, 0, 20).content()).isEmpty();
    }

    @Test
    void aFlagWithoutACase_waitsForTheSeller() {
        activate();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        jdbc.update("UPDATE milestone SET status = 'AWAITING_SELLER_RESPONSE', seller_declared_weight = 1000,"
                + " seller_evidence_file_id = 'f1', seller_first_declared_at = ?, seller_declaration_count = 1,"
                + " buyer_received_weight = 900, buyer_evidence_file_id = 'f2', buyer_received_at = ?,"
                + " flag_issue_type = 'QUANTITY', flagged_at = ? WHERE milestone_id = ?", Timestamp.from(now),
                Timestamp.from(now), Timestamp.from(now), first.milestoneId());

        DisputeRow row = onlyDispute(seller, true);
        assertThat(row.kind() + " " + row.reason() + " " + row.status() + " " + row.againstMe())
                .isEqualTo("FLAG QUANTITY AWAITING_RESPONSE true");
        assertThat(row.caseId()).isNull();
        assertThat(tasks.execute(seller).tasks()).singleElement().satisfies(t -> {
            assertThat(t.type().name()).isEqualTo("RESPOND_TO_FLAG");
            assertThat(t.dueAt()).isEqualTo(row.dueAt());
        });
    }

    @Test
    void theCalendar_usesTheEffectiveDeadline_andThePlannedAmount() throws Exception {
        activate();

        List<MilestoneRow> december = myMilestones.execute(buyer, LocalDate.of(2036, 12, 16), LocalDate.of(2036, 12, 31),
                null);
        assertThat(december).singleElement().satisfies(m -> {
            assertThat(m.quantityKg().toString()).isEqualTo("1000");
            assertThat(m.deliveryDeadline()).as("15 December plus 2 business days").isEqualTo("2036-12-17");
            assertThat(m.amount().wire()).isEqualTo("95000000.00");
        });
        List<MilestoneRow> both = myMilestones.execute(seller, LocalDate.of(2036, 12, 1), LocalDate.of(2037, 2, 28),
                SignerRole.SELLER);
        assertThat(both).extracting(MilestoneRow::milestoneIndex).containsExactly(1, 2);
        assertThat(both.get(1).amount().wire()).as("not locked yet: 1500.5 kg at the agreed price")
                .isEqualTo("142547500.00");
        assertThat(myMilestones.execute(seller, LocalDate.of(2036, 12, 1), LocalDate.of(2037, 2, 28), SignerRole.BUYER))
                .isEmpty();
        FrozenSchemas.assertApiSchema("openapi/golden-flow-api.yaml", "MyMilestoneRow",
                json.valueToTree(MyWorkResponses.MilestoneRow.from(both.get(0))));
        assertThatThrownBy(() -> myMilestones.execute(buyer, TODAY, TODAY.minusDays(1), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> myMilestones.execute(buyer, TODAY, TODAY.plusDays(367), null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theFiles_areOnlyMine_newestFirst_andSearchable() {
        activate();
        String older = file("image/png", Instant.now().minusSeconds(60));
        String newer = file("application/pdf", Instant.now());
        file(null, Instant.now());

        assertThat(files.execute(buyer, null, null, 0, 20).content()).extracting(f -> f.file().fileId())
                .containsExactly(newer, older);
        assertThat(files.execute(buyer, "htx bán", FileKind.MILESTONE_EVIDENCE, 0, 20).totalElements()).isEqualTo(2);
        assertThat(files.execute(buyer, older.substring(0, 13), null, 0, 20).content()).hasSize(1);
        assertThat(files.execute(buyer, "Milestone-Evidence-" + older.toUpperCase() + ".PNG", null, 0, 20).content())
                .hasSize(1);
        assertThat(files.execute(buyer, "%", null, 0, 20).content()).isEmpty();
        assertThat(files.execute(buyer, null, FileKind.CONTRACT_DOCUMENT, 0, 20).content()).isEmpty();
        assertThat(files.execute(UUID.randomUUID().toString(), null, null, 0, 20).content()).isEmpty();
    }

    @Test
    void theList_isWhatGetAnswers_withCountsAndTheNextDeliveryFirst() throws Exception {
        activate();
        jdbc.update("UPDATE milestone SET expected_delivery_date = '2037-06-01' WHERE contract_id = ?", id);
        String running = id;
        String unsigned = offered();
        String withdrawn = offered();
        jdbc.update("UPDATE contracts SET status = 'WITHDRAWN' WHERE contract_id = ?", withdrawn);

        ContractPageView page = list.execute(mine(), new PageQuery(0, 20, PageQuery.NEXT_DELIVERY, false));

        assertThat(page.page().content()).extracting(c -> c.coffee().contractId())
                .as("the terms of the unsigned one deliver in December 2036")
                .containsExactly(unsigned, running, withdrawn);
        assertThat(page.statusCounts()).containsOnly(org.assertj.core.api.Assertions.entry(ContractStatus.ACTIVE, 1L),
                org.assertj.core.api.Assertions.entry(ContractStatus.OFFERED, 1L),
                org.assertj.core.api.Assertions.entry(ContractStatus.WITHDRAWN, 1L));
        assertThat(page.page().content().get(1).coffee().milestones()).hasSize(2);
        FrozenSchemas.assertApiSchema("openapi/golden-flow-api.yaml", "ContractPage",
                json.readTree(json.writeValueAsString(ContractPageResponse.from(page))));
        verify(listings, never()).getListing(any());
    }

    @Test
    void anEndedContract_saysHow_andOnlyItsBuyerAsksTheListing() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        jdbc.update("UPDATE contracts SET status = 'WITHDRAWN' WHERE contract_id = ?", id);
        transactions.inTransaction(() -> moments.append(ContractMoment.ended(id, ContractMoment.Type.WITHDRAWN,
                SignerRole.SELLER, now)));
        when(listings.getListing(any())).thenReturn(listing("PARTIALLY_COMMITTED")).thenReturn(listing("CLOSED"))
                .thenThrow(new ListingNotFoundException("x"))
                .thenThrow(new ListingServiceUnavailableException("down", null));

        assertThat(read(seller).overview().listingAvailable()).isNull();
        var ended = read(buyer).overview();
        assertThat(ended.endReason()).isEqualTo(EndReason.WITHDRAWN_BY_SELLER);
        assertThat(ended.endedAt()).isEqualTo(now);
        assertThat(ended.nextStep()).isNull();
        assertThat(ended.availableActions()).isEmpty();
        assertThat(ended.listingAvailable()).isTrue();
        assertThat(read(buyer).overview().listingAvailable()).isFalse();
        assertThat(read(buyer).overview().listingAvailable()).isFalse();
        assertThat(read(buyer).overview().listingAvailable()).as("product-service is down").isNull();
    }

    private String offered() {
        String contractId = UUID.randomUUID().toString();
        CanonicalTerms terms = CanonicalTerms.of(ContractTermsSnapshot.assemble(input(), goods(), template, rules),
                canonicalizer);
        contracts.save(Contract.offerCoffee(new ContractId(contractId), goods().listingId().toString(), buyer, seller,
                "HTX Mua", "HTX Bán", "buyer@example.com", "seller@example.com", terms));
        return contractId;
    }

    /** ACTIVE, the first milestone funded and waiting for the weighing, the second not funded yet. */
    private void activate() {
        jdbc.update("UPDATE contracts SET status = 'ACTIVE' WHERE contract_id = ?", id);
        Contract active = contracts.findById(new ContractId(id)).orElseThrow();
        List<Milestone> planned = transactions.inTransaction(
                () -> funding.planOnActivation(active, Instant.now(), id, null));
        first = planned.get(0);
        second = planned.get(1);
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("UPDATE milestone SET funding_status = 'LOCKED', effective_unit_price = 95000.00,"
                + " batch_amount = 95000000, funding_requested_at = ?, funding_locked_at = ?, status = 'IN_PROGRESS'"
                + " WHERE milestone_id = ?", now, now, first.milestoneId());
    }

    private void sign(SignerRole role, String hash) {
        transactions.inTransaction(() -> {
            jdbc.execute("SET FOREIGN_KEY_CHECKS = 0");
            jdbc.update("INSERT INTO signature (signature_id, contract_id, signer_role, signer_user_id, otp_id,"
                            + " consent_id, auth_time, signed_at, signed_content_hash) VALUES (?, ?, ?, ?, ?, ?, NOW(6),"
                            + " NOW(6), ?)", UUID.randomUUID().toString(), id, role.name(), buyer,
                    UUID.randomUUID().toString(), UUID.randomUUID().toString(), hash);
            jdbc.execute("SET FOREIGN_KEY_CHECKS = 1");
        });
    }

    private void store(BreachCase decided) {
        transactions.inTransaction(() -> {
            breachCases.insert(BreachCase.reportedByParty(decided.breachCaseId(), decided.contractId(),
                    decided.milestoneId(), decided.requestedBy(), decided.allegedBreachingRole(),
                    decided.breachReasonCode(), decided.severity(), decided.evidenceFileIds(), decided.reportedAt()));
            breachCases.update(decided);
        });
    }

    private String file(String type, Instant at) {
        String fileId = UUID.randomUUID().toString();
        transactions.inTransaction(() -> evidence.insert(new MilestoneEvidenceFile(fileId, first.milestoneId(), id,
                seller, SignerRole.SELLER, at.truncatedTo(ChronoUnit.MICROS), EvidenceScanStatus.PROCESSING, type,
                type == null ? null : 10L), UUID.randomUUID().toString()));
        return fileId;
    }

    private CoffeeContractView read(String user) {
        return get.execute(id, user, Set.of("BUYER", "SELLER")).coffee();
    }

    private List<String> types(String user) {
        return tasks.execute(user).tasks().stream().map(t -> t.type().name()).toList();
    }

    private DisputeRow onlyDispute(String user, Boolean open) {
        List<DisputeRow> rows = disputes.execute(user, open, 0, 20).content();
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    private ContractFilter mine() {
        return new ContractFilter(buyer, null, null, null, null, null, null, null, null);
    }

    private static ListingResponse listing(String status) {
        return new ListingResponse("l", "s", "p", "Cà phê", "KG", null, null, "1.00", status, "v");
    }
}
