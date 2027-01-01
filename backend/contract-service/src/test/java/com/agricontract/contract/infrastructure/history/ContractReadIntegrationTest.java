package com.agricontract.contract.infrastructure.history;

import com.agricontract.contract.application.dto.ContractReadViews.CounterpartyContact;
import com.agricontract.contract.application.dto.ContractReadViews.FileKind;
import com.agricontract.contract.application.dto.ContractReadViews.TermsChange;
import com.agricontract.contract.application.dto.ContractReadViews.TimelineEntry;
import com.agricontract.contract.application.dto.UpdateContractTermsCommand;
import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.application.exception.UserServiceUnavailableException;
import com.agricontract.contract.application.port.CounterpartyContactPort;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.ContractReadAccess;
import com.agricontract.contract.application.usecase.GetCounterpartyContactUseCase;
import com.agricontract.contract.application.usecase.ListContractBreachCasesUseCase;
import com.agricontract.contract.application.usecase.ListContractFilesUseCase;
import com.agricontract.contract.application.usecase.ListContractTimelineUseCase;
import com.agricontract.contract.application.usecase.ListTermsRevisionsUseCase;
import com.agricontract.contract.application.usecase.UpdateContractTermsUseCase;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.history.ContractMoment;
import com.agricontract.contract.domain.model.milestone.EvidenceScanStatus;
import com.agricontract.contract.domain.model.milestone.MilestoneEvidenceFile;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.terms.ContractTemplateProfile;
import com.agricontract.contract.domain.model.terms.ContractTermsInput;
import com.agricontract.contract.domain.model.terms.ContractTermsRules;
import com.agricontract.contract.domain.model.terms.ContractTermsSnapshot;
import com.agricontract.contract.domain.model.terms.TermsCanonicalizer;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.infrastructure.config.BusinessCalendarConfiguration;
import com.agricontract.contract.infrastructure.messaging.OutboxContractEventPublisher;
import com.agricontract.contract.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.contract.infrastructure.persistence.breach.JdbcBreachCaseRepository;
import com.agricontract.contract.infrastructure.persistence.history.JdbcContactAccessLogRepository;
import com.agricontract.contract.infrastructure.persistence.history.JdbcContractMomentRepository;
import com.agricontract.contract.infrastructure.persistence.history.JdbcContractTimelineReader;
import com.agricontract.contract.infrastructure.persistence.history.JdbcTermsRevisionRepository;
import com.agricontract.contract.infrastructure.persistence.idempotency.JdbcIdempotencyStore;
import com.agricontract.contract.infrastructure.persistence.mapper.ContractMapper;
import com.agricontract.contract.infrastructure.persistence.milestone.JdbcMilestoneEvidenceRepository;
import com.agricontract.contract.infrastructure.persistence.repository.ContractRepositoryImpl;
import com.agricontract.contract.infrastructure.persistence.signature.JdbcSignatureRepository;
import com.agricontract.contract.infrastructure.terms.ContractTermsConfiguration;
import com.agricontract.contract.infrastructure.terms.JcsTermsCanonicalizer;
import com.agricontract.contract.infrastructure.terms.JsonTermsComparison;
import com.agricontract.eventing.EventingAutoConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.goods;
import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.input;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The read operations of one contract (#1052) on real MySQL: content, order, and who may read. */
@DataJpaTest(properties = "agricontract.eventing.outbox.enabled=false")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration({JacksonAutoConfiguration.class, EventingAutoConfiguration.class})
@Import({SpringTransactionRunner.class, BusinessCalendarConfiguration.class, ContractRepositoryImpl.class,
        JdbcSignatureRepository.class, ContractMapper.class, JcsTermsCanonicalizer.class,
        ContractTermsConfiguration.class, JdbcIdempotencyStore.class, OutboxContractEventPublisher.class,
        UpdateContractTermsUseCase.class, JdbcTermsRevisionRepository.class, JdbcContractMomentRepository.class,
        JdbcContactAccessLogRepository.class, JdbcContractTimelineReader.class, JsonTermsComparison.class,
        JdbcMilestoneEvidenceRepository.class, JdbcBreachCaseRepository.class, ContractReadAccess.class,
        ListContractFilesUseCase.class, ListContractTimelineUseCase.class, ListTermsRevisionsUseCase.class,
        ListContractBreachCasesUseCase.class, GetCounterpartyContactUseCase.class,
        ContractReadIntegrationTest.Time.class})
@Testcontainers
class ContractReadIntegrationTest {
    private static final String BUYER = "0b7e3b7a-1c1e-4c5e-9f0a-3d2b1a0c9e8f";
    private static final String SELLER = "5a4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a";
    private static final String STRANGER = "11111111-2222-4333-8444-555555555555";
    private static final Set<String> AS_BUYER = Set.of("BUYER");
    private static final Set<String> AS_SELLER = Set.of("SELLER");

    @TestConfiguration
    static class Time {
        @Bean
        Clock clock() {
            return Clock.systemUTC();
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

    @Autowired ListContractFilesUseCase files;
    @Autowired ListContractTimelineUseCase timeline;
    @Autowired ListTermsRevisionsUseCase revisions;
    @Autowired ListContractBreachCasesUseCase breachCaseList;
    @Autowired GetCounterpartyContactUseCase contact;
    @Autowired UpdateContractTermsUseCase updateTerms;
    @Autowired JdbcMilestoneEvidenceRepository evidence;
    @Autowired JdbcBreachCaseRepository breachCases;
    @Autowired JdbcContractMomentRepository moments;
    @Autowired ContractRepositoryImpl contracts;
    @Autowired TransactionRunner transactions;
    @Autowired TermsCanonicalizer canonicalizer;
    @Autowired ContractTermsRules rules;
    @Autowired ContractTemplateProfile template;
    @Autowired JdbcTemplate jdbc;
    @MockBean CounterpartyContactPort contacts;

    private String id;

    @BeforeEach
    void offer() {
        id = UUID.randomUUID().toString();
        CanonicalTerms terms = CanonicalTerms.of(ContractTermsSnapshot.assemble(input(), goods(), template, rules),
                canonicalizer);
        contracts.save(Contract.offerCoffee(new ContractId(id), goods().listingId().toString(), BUYER, SELLER,
                "HTX Mua", "HTX Bán", "buyer@example.com", "seller@example.com", terms));
    }

    @Test
    void everyRead_is404ForAnUnknownContract_and403ForAStranger() {
        for (Consumer<String> read : List.<Consumer<String>>of(
                c -> files.execute(c, null, STRANGER, AS_BUYER), c -> timeline.execute(c, STRANGER, AS_BUYER),
                c -> revisions.execute(c, STRANGER, AS_BUYER),
                c -> breachCaseList.execute(c, 0, 20, STRANGER, AS_BUYER),
                c -> contact.execute(c, STRANGER, AS_BUYER))) {
            assertThatThrownBy(() -> read.accept(UUID.randomUUID().toString()))
                    .isInstanceOf(ContractNotFoundException.class);
            assertThatThrownBy(() -> read.accept(id)).isInstanceOf(UnauthorizedContractAccessException.class);
        }
        verify(contacts, never()).find(any());
    }

    @Test
    void staffRead_onlyWhereTheOperationNamesThem() {
        assertThat(files.execute(id, null, STRANGER, Set.of("ARBITRATOR"))).isEmpty();
        assertThat(timeline.execute(id, STRANGER, Set.of("OPERATOR"))).hasSize(1);
        assertThat(breachCaseList.execute(id, 0, 20, STRANGER, Set.of("OPERATOR")).content()).isEmpty();
        assertThatThrownBy(() -> files.execute(id, null, STRANGER, Set.of("OPERATOR")))
                .isInstanceOf(UnauthorizedContractAccessException.class);
        assertThatThrownBy(() -> revisions.execute(id, STRANGER, Set.of("ARBITRATOR", "ADMIN")))
                .isInstanceOf(UnauthorizedContractAccessException.class);
    }

    @Test
    void aTermsChange_isOneRevision_withTheFieldsThatChanged_andAReplayAddsNone() {
        UUID key = UUID.randomUUID();
        updateTerms.execute(new UpdateContractTermsCommand(id, SELLER, key, withPrice("96000.00")));
        updateTerms.execute(new UpdateContractTermsCommand(id, SELLER, key, withPrice("96000.00")));
        updateTerms.execute(new UpdateContractTermsCommand(id, BUYER, UUID.randomUUID(), withPrice("95500.00")));

        var list = revisions.execute(id, BUYER, AS_BUYER);

        assertThat(list).hasSize(2);
        assertThat(list.get(0).revisedBy()).isEqualTo(SignerRole.BUYER);
        assertThat(list.get(0).changes()).contains(new TermsChange("/agreedPrice", "96000.00", "95500.00"));
        assertThat(list.get(1).revisedBy()).isEqualTo(SignerRole.SELLER);
        // The price and the total that follows from it; nothing else.
        assertThat(list.get(1).changes()).extracting(TermsChange::field)
                .containsExactly("/agreedPrice", "/totalContractValue");
        assertThat(timeline.execute(id, SELLER, AS_SELLER)).extracting(e -> e.type() + " " + e.actor())
                .containsExactly("OFFERED BUYER", "TERMS_REVISED SELLER", "TERMS_REVISED BUYER");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM contract_terms_revision WHERE contract_id = ?", id))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
    }

    @Test
    void theTimeline_readsEveryStoredMoment_oldestFirst() {
        Instant t = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MILLIS);
        String milestone = milestone(1, t);
        jdbc.update("UPDATE milestone SET funding_status = 'LOCKED', effective_unit_price = 95000.00,"
                        + " batch_amount = 902500000, funding_requested_at = ?, funding_locked_at = ?,"
                        + " status = 'SETTLED', seller_declared_weight = 9500, seller_evidence_file_id = 'f1',"
                        + " seller_first_declared_at = ?, seller_declaration_count = 1, buyer_received_weight = 9500,"
                        + " buyer_evidence_file_id = 'f2', buyer_received_at = ?, settlement_path = 'CLEAN_CONFIRMED',"
                        + " billable_quantity_kg = 9500, seller_amount = 902500000, buyer_refund_amount = 0,"
                        + " settled_at = ? WHERE milestone_id = ?", at(t, 1), at(t, 3), at(t, 4), at(t, 5), at(t, 6),
                milestone);
        transactions.inTransaction(() -> {
            moments.append(new ContractMoment(id, ContractMoment.Type.FUNDING_FAILED, null, 1,
                    VndAmount.parse("902500000.00"), t.plusSeconds(2)));
            moments.append(ContractMoment.ended(id, ContractMoment.Type.TERMINATED, SignerRole.SELLER,
                    t.plusSeconds(9)));
        });
        jdbc.update("INSERT INTO mutual_termination_proposal (proposal_id, contract_id, proposed_by, proposed_at,"
                + " expires_at, proposal_number) VALUES (?, ?, 'BUYER', ?, ?, 1)", UUID.randomUUID().toString(), id,
                at(t, 8), at(t, 999));

        List<TimelineEntry> entries = timeline.execute(id, BUYER, AS_BUYER);

        assertThat(entries).extracting(e -> e.type() + " " + e.actor() + " " + e.milestoneIndex() + " "
                + (e.amount() == null ? null : e.amount().wire())).containsExactly(
                "OFFERED BUYER null null", "DEPOSIT_LOCKED SYSTEM null null", "ACTIVATED SYSTEM null null",
                "FUNDING_FAILED SYSTEM 1 902500000.00", "MILESTONE_FUNDED SYSTEM 1 902500000.00",
                "RECEIVED BUYER 1 null", "CONFIRMED BUYER 1 null", "SETTLED SYSTEM 1 902500000.00",
                "TERMINATION_PROPOSED BUYER null null", "TERMINATED SELLER null null");
        assertThat(entries.get(1).at()).isEqualTo(t);
    }

    @Test
    void theFiles_areNewestFirst_withoutThoseUploadedBeforeTheirSizeWasKept() {
        Instant t = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        String milestone = milestone(1, t);
        String pdf = file(milestone, "application/pdf", 2048L, t);
        String photo = file(milestone, "image/png", 10L, t.plusSeconds(5));
        file(milestone, null, null, t.plusSeconds(9));
        transactions.inTransaction(() -> evidence.recordScanOutcome(photo, EvidenceScanStatus.READY, null, t));

        List<MilestoneEvidenceFile> rows = files.execute(id, null, SELLER, AS_SELLER);

        assertThat(rows).extracting(MilestoneEvidenceFile::fileId).containsExactly(photo, pdf);
        assertThat(rows.get(0).scanStatus()).isEqualTo(EvidenceScanStatus.READY);
        assertThat(rows.get(1).fileName()).isEqualTo("milestone-evidence-" + pdf + ".pdf");
        assertThat(rows.get(1).sizeBytes()).isEqualTo(2048);
        assertThat(files.execute(id, FileKind.MILESTONE_EVIDENCE, SELLER, AS_SELLER)).hasSize(2);
        assertThat(files.execute(id, FileKind.CONTRACT_DOCUMENT, SELLER, AS_SELLER)).isEmpty();
    }

    @Test
    void theBreachCases_areThisContractsOnly_newestFirst_inPages() {
        Instant t = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        String milestone = milestone(1, t);
        for (int i = 0; i < 3; i++) {
            BreachCase opened = BreachCase.reportedByBuyer("case-" + i + id.substring(0, 8), id, milestone,
                    BreachReasonCode.SHORTFALL, List.of(), t.plusSeconds(i));
            transactions.inTransaction(() -> breachCases.insert(opened));
        }

        var first = breachCaseList.execute(id, 0, 2, BUYER, AS_BUYER);
        assertThat(first.totalElements()).isEqualTo(3);
        assertThat(first.totalPages()).isEqualTo(2);
        assertThat(first.content()).extracting(c -> c.breachCaseId().substring(0, 6))
                .containsExactly("case-2", "case-1");
        assertThat(breachCaseList.execute(id, 1, 2, BUYER, AS_BUYER).content()).hasSize(1);
        for (int[] bad : new int[][] {{-1, 20}, {0, 0}, {0, 101}}) {
            assertThatThrownBy(() -> breachCaseList.execute(id, bad[0], bad[1], BUYER, AS_BUYER))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void theContact_isTheOtherPartys_whileActiveOnly_andEveryReadIsLogged() {
        assertThatThrownBy(() -> contact.execute(id, BUYER, AS_BUYER))
                .isInstanceOfSatisfying(ContractConflictException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CONTRACT_NOT_ACTIVE"));
        verify(contacts, never()).find(any());

        jdbc.update("UPDATE contracts SET status = 'ACTIVE' WHERE contract_id = ?", id);
        when(contacts.find(SELLER)).thenReturn(new CounterpartyContact("HTX Bán mới", "0901234567", " "));
        when(contacts.find(BUYER)).thenReturn(new CounterpartyContact(null, null, null));
        assertThat(contact.execute(id, BUYER, AS_BUYER)).isEqualTo(new CounterpartyContact("HTX Bán mới", "0901234567",
                null));
        assertThat(contact.execute(id, SELLER, AS_SELLER).organizationName()).isEqualTo("HTX Mua");
        assertThat(jdbc.queryForList("SELECT CONCAT(reader_user_id, '>', subject_user_id) FROM contact_access_log"
                + " WHERE contract_id = ? ORDER BY access_id", String.class, id))
                .containsExactly(BUYER + ">" + SELLER, SELLER + ">" + BUYER);

        when(contacts.find(SELLER)).thenThrow(new UserServiceUnavailableException("down", null));
        assertThatThrownBy(() -> contact.execute(id, BUYER, AS_BUYER))
                .isInstanceOf(UserServiceUnavailableException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM contact_access_log WHERE contract_id = ?",
                Integer.class, id)).isEqualTo(2);
    }

    private static Timestamp at(Instant t, int seconds) {
        return Timestamp.from(t.plusSeconds(seconds));
    }

    private String milestone(int index, Instant created) {
        String milestoneId = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO milestone (milestone_id, contract_id, milestone_index, committed_quantity,"
                + " expected_delivery_date, grace_days, funding_scheduled_date, status, funding_status, created_at)"
                + " VALUES (?, ?, ?, 9500, '2027-06-10', 2, '2027-06-01', 'CREATED', 'NOT_REQUESTED', ?)",
                milestoneId, id, index, Timestamp.from(created));
        return milestoneId;
    }

    private String file(String milestoneId, String type, Long size, Instant uploadedAt) {
        String fileId = UUID.randomUUID().toString();
        transactions.inTransaction(() -> evidence.insert(new MilestoneEvidenceFile(fileId, milestoneId, id, SELLER,
                SignerRole.SELLER, uploadedAt, EvidenceScanStatus.PROCESSING, type, size),
                UUID.randomUUID().toString()));
        return fileId;
    }

    private static ContractTermsInput withPrice(String price) {
        ContractTermsInput t = input();
        return new ContractTermsInput(VndAmount.parse(price), t.currency(), t.milestoneSchedule(), t.qualityTerms(),
                t.deliveryTerms(), t.inspectionTerms(), t.priceBand(), t.priceAdjustmentRule(), t.toleranceRate(),
                t.shortfallPenaltyThreshold(), t.buyerPenaltyRate(), t.sellerPenaltyRate(),
                t.forceMajeureReportWindowDays(), t.buyerConfirmWindowDays(), t.buyerDepositRate(),
                t.disputeFloorReleaseRate(), t.sellerDepositRate(), t.level2InspectorOrg(), t.legalProfile(),
                t.fundingLeadBusinessDays());
    }
}
