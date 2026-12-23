package com.agricontract.escrow.infrastructure.persistence;

import com.agricontract.escrow.application.dto.EscrowSummary;
import com.agricontract.escrow.application.dto.EscrowSummary.NextPayout;
import com.agricontract.escrow.application.usecase.GetEscrowSummaryUseCase;
import com.agricontract.escrow.domain.model.EscrowPosition;
import com.agricontract.escrow.domain.model.EscrowPositionStatus;
import com.agricontract.escrow.domain.model.FailedMoneyLeg;
import com.agricontract.escrow.domain.model.FailedMoneyLeg.Kind;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** The escrow reads (#899) over the real tables: no Docker, no pass. */
class JdbcEscrowPositionRepositoryTest {

    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");
    private static final Instant NOVEMBER = Instant.parse("2026-11-20T03:00:00Z");
    /** 1 December 00:30 in Vietnam, still 30 November in UTC. */
    private static final Instant DECEMBER = Instant.parse("2026-11-30T17:30:00Z");
    private static final Clock NOW = Clock.fixed(Instant.parse("2026-12-10T03:00:00Z"), ZoneOffset.UTC);

    private static JdbcTemplate db;

    private final String buyer = id();
    private final String seller = id();
    private final String contract = id();
    private final JdbcEscrowPositionRepository positions = new JdbcEscrowPositionRepository(db);
    private final GetEscrowSummaryUseCase summary =
            new GetEscrowSummaryUseCase(positions, new JdbcEscrowContractRepository(db), NOW);

    @BeforeAll
    static void start() {
        MYSQL.start();
        var source = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Flyway.configure().dataSource(source).locations("classpath:db/migration").load().migrate();
        db = new JdbcTemplate(source);
    }

    @AfterAll
    static void stop() {
        MYSQL.stop();
    }

    @BeforeEach
    void contractOfTheTwo() {
        for (String table : List.of("settlement_leg", "remedy_leg", "remedy_decision", "escrow_milestone", "deposit_leg",
                "escrow_contract")) {
            db.update("DELETE FROM " + table);
        }
        contract(contract);
    }

    @Test
    void aSettledMilestoneIsSplitIntoReleasedAndRefunded_andTheRestStaysLocked() {
        deposit("BUYER", buyer, "50.00", "LOCKED", null);
        deposit("SELLER", seller, "20.00", "RETURNED", null);
        String first = milestone(1, "100.00", "SETTLED", NOVEMBER);
        settlement(first, "RELEASE_TO_SELLER", seller, "90.00", "COMPLETED", DECEMBER);
        settlement(first, "REFUND_TO_BUYER", buyer, "10.00", "COMPLETED", DECEMBER.plusSeconds(5));
        String second = milestone(2, "70.00", "SETTLING", NOVEMBER);
        settlement(second, "RELEASE_TO_SELLER", seller, "60.00", "COMPLETED", DECEMBER);
        settlement(second, "REFUND_TO_BUYER", buyer, "10.00", "FAILED", DECEMBER);

        List<EscrowPosition> found = positions.findByContract(contract);

        assertThat(found).extracting(p -> p.fundType().name(), EscrowPosition::status, p -> p.locked().toPlainString(),
                        p -> p.released().toPlainString(), p -> p.refunded().toPlainString())
                .containsExactly(tuple("BUYER_DEPOSIT", EscrowPositionStatus.LOCKED, "50.00", "0", "0"),
                        tuple("SELLER_DEPOSIT", EscrowPositionStatus.CLOSED, "0.00", "0", "20.00"),
                        tuple("MILESTONE_PAYMENT", EscrowPositionStatus.CLOSED, "0.00", "90.00", "10.00"),
                        tuple("MILESTONE_PAYMENT", EscrowPositionStatus.PAYOUT_PENDING, "10.00", "60.00", "0"));
        assertThat(found.get(2).closedAt()).isEqualTo(DECEMBER.plusSeconds(5));
        assertThat(found.get(3).closedAt()).isNull();
        assertThat(found.get(3).failureReason()).isEqualTo("bank said no");
    }

    @Test
    void aForfeitedDepositIsReleasedToTheOther_andCloses() {
        deposit("BUYER", buyer, "50.00", "LOCKED", null);
        remedy("DEPOSIT_FORFEITURE", "BUYER_DEPOSIT", null, seller, "50.00", "COMPLETED", DECEMBER);

        assertThat(positions.findByContract(contract)).singleElement().satisfies(p -> {
            assertThat(p.status()).isEqualTo(EscrowPositionStatus.CLOSED);
            assertThat(p.released()).isEqualByComparingTo("50");
        });
        assertThat(summary.execute(buyer).releasedThisMonth()).isEqualByComparingTo("50");
        assertThat(summary.execute(buyer).receivedThisMonth()).isZero();
        assertThat(summary.execute(seller).receivedThisMonth()).isEqualByComparingTo("50");
        assertThat(summary.execute(seller).releasedThisMonth()).isZero();
    }

    @Test
    void aRefusedLockIsFailedOnlyWhenNothingIsResent() {
        deposit("BUYER", buyer, "50.00", "FAILED", DECEMBER);
        deposit("SELLER", seller, "20.00", "FAILED", null);
        milestone(1, "100.00", "FUNDING_FAILED", null);

        assertThat(positions.findByContract(contract)).extracting(EscrowPosition::status).containsExactly(
                EscrowPositionStatus.LOCK_PENDING, EscrowPositionStatus.LOCK_FAILED, EscrowPositionStatus.LOCK_FAILED);
    }

    @Test
    void theSummaryCountsTheVietnameseMonth_andNamesWhatTheSellerIsStillOwed() {
        String old = milestone(1, "30.00", "SETTLED", NOVEMBER.minusSeconds(60));
        settlement(old, "RELEASE_TO_SELLER", seller, "30.00", "COMPLETED", NOVEMBER);
        String thisMonth = milestone(2, "40.00", "SETTLED", NOVEMBER.minusSeconds(50));
        settlement(thisMonth, "RELEASE_TO_SELLER", seller, "40.00", "COMPLETED", DECEMBER);
        String onItsWay = milestone(3, "100.00", "SETTLING", NOVEMBER.minusSeconds(40));
        settlement(onItsWay, "RELEASE_TO_SELLER", seller, "80.00", "REQUESTED", DECEMBER);
        settlement(onItsWay, "REFUND_TO_BUYER", buyer, "20.00", "REQUESTED", DECEMBER);
        String held = milestone(4, "70.00", "LOCKED", NOVEMBER);
        milestone(5, "70.00", "FUNDING_PENDING", null);

        EscrowSummary ofSeller = summary.execute(seller);
        assertThat(ofSeller.locked()).isZero();
        assertThat(ofSeller.receivedThisMonth()).isEqualByComparingTo("40");
        assertThat(ofSeller.nextPayouts()).containsExactly(
                new NextPayout(contract, onItsWay, new BigDecimal("80.00")),
                new NextPayout(contract, held, new BigDecimal("70.00")));

        EscrowSummary ofBuyer = summary.execute(buyer);
        assertThat(ofBuyer.locked()).isEqualByComparingTo("170");
        assertThat(ofBuyer.releasedThisMonth()).isEqualByComparingTo("40");
        assertThat(ofBuyer.nextPayouts()).isEmpty();
        assertThat(summary.execute(id())).isEqualTo(
                new EscrowSummary(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()));
    }

    @Test
    void failedLegsComeOldestFirst_byKindAndByPage() {
        deposit("BUYER", buyer, "50.00", "FAILED", null);
        deposit("SELLER", seller, "20.00", "LOCKED", null);
        String m = milestone(1, "100.00", "SETTLING", NOVEMBER);
        settlement(m, "RELEASE_TO_SELLER", seller, "100.00", "FAILED", NOVEMBER.minusSeconds(9));
        remedy("DEPOSIT_FORFEITURE", "SELLER_DEPOSIT", null, buyer, "20.00", "FAILED", DECEMBER);

        assertThat(positions.findFailed(null, 0, 10)).extracting(FailedMoneyLeg::kind, FailedMoneyLeg::milestoneId)
                .containsExactly(tuple(Kind.SETTLEMENT_LEG, m), tuple(Kind.DEPOSIT_LOCK, null),
                        tuple(Kind.REMEDY_LEG, null));
        assertThat(positions.countFailed(null)).isEqualTo(3);
        assertThat(positions.findFailed(null, 2, 2)).extracting(FailedMoneyLeg::kind).containsExactly(Kind.REMEDY_LEG);
        assertThat(positions.findFailed(Kind.DEPOSIT_LOCK, 0, 10)).singleElement().satisfies(leg -> {
            assertThat(leg.failureReason()).isEqualTo("bank said no");
            assertThat(leg.nextAttemptAt()).isNull();
        });
        assertThat(positions.countFailed(Kind.DEPOSIT_LOCK)).isEqualTo(1);
    }

    private void contract(String contractId) {
        db.update("INSERT INTO escrow_contract (contract_id, buyer_id, seller_id, created_at) VALUES (?, ?, ?, ?)",
                contractId, buyer, seller, at(NOVEMBER));
    }

    private void deposit(String party, String user, String amount, String status, Instant nextAttempt) {
        boolean held = status.equals("LOCKED") || status.startsWith("RETURN");
        db.update("INSERT INTO deposit_leg (leg_id, contract_id, leg, user_id, amount, status, request_event_id,"
                        + " ledger_entry_id, next_attempt_at, last_failure_reason, return_request_event_id,"
                        + " return_ledger_entry_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id(), contract, party, user, amount, status, id(), held ? id() : null, at(nextAttempt),
                status.equals("FAILED") ? "bank said no" : null, status.startsWith("RETURN") ? id() : null,
                status.equals("RETURNED") ? id() : null, at(NOVEMBER), at(NOVEMBER));
    }

    private String milestone(int index, String amount, String status, Instant lockedAt) {
        String id = id();
        boolean settling = status.startsWith("SETTL");
        db.update("INSERT INTO escrow_milestone (milestone_id, contract_id, milestone_index, buyer_id, batch_amount,"
                        + " funding_requested_at, funding_request_event_id, status, request_event_id, ledger_entry_id,"
                        + " locked_at, settlement_event_id, settled_at, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, contract, index, buyer, amount, at(NOVEMBER), id(), status, id(), lockedAt == null ? null : id(),
                at(lockedAt), settling ? id() : null, status.equals("SETTLED") ? at(DECEMBER) : null, at(NOVEMBER),
                at(DECEMBER));
        return id;
    }

    private void settlement(String milestone, String entryType, String payee, String amount, String status, Instant at) {
        db.update("INSERT INTO settlement_leg (leg_id, contract_id, milestone_id, trigger_event_id, entry_type,"
                        + " fund_type, user_id, amount, request_event_id, status, ledger_entry_id, last_failure_reason,"
                        + " created_at, updated_at) VALUES (?, ?, ?, ?, ?, 'MILESTONE_PAYMENT', ?, ?, ?, ?, ?, ?, ?, ?)",
                id(), contract, milestone, id(), entryType, payee, amount, id(), status,
                status.equals("COMPLETED") ? id() : null, status.equals("FAILED") ? "bank said no" : null, at(at), at(at));
    }

    private void remedy(String type, String fund, String milestone, String payee, String amount, String status,
                        Instant at) {
        String decision = id();
        db.update("INSERT INTO remedy_decision (remedy_decision_id, contract_id, event_id, status, created_at)"
                + " VALUES (?, ?, ?, 'ACCEPTED', ?)", decision, contract, id(), at(at));
        db.update("INSERT INTO remedy_leg (remedy_leg_id, remedy_decision_id, contract_id, milestone_id, remedy_type,"
                        + " entry_type, fund_type, user_id, amount, request_event_id, status, ledger_entry_id,"
                        + " failure_reason, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id(), decision, contract, milestone, type, type, fund, payee, amount, id(), status,
                status.equals("COMPLETED") ? id() : null, status.equals("FAILED") ? "bank said no" : null, at(at), at(at));
    }

    private static Timestamp at(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }
}
