package com.agricontract.bank.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agricontract.bank.domain.exception.DuplicateLedgerEntryException;
import com.agricontract.bank.domain.exception.InvalidLedgerEntryException;
import com.agricontract.bank.domain.model.EntryType;
import com.agricontract.bank.domain.model.FundType;
import com.agricontract.bank.domain.model.LedgerEntry;
import com.agricontract.bank.domain.model.Money;
import com.agricontract.bank.infrastructure.persistence.JdbcLedgerEntryRepository;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.utility.MountableFile;

/** Ledger invariants enforced by the real database: production migration plus the actual runtime grants. */
class LedgerSchemaMySqlTest {
    private static final String RUNTIME_PASSWORD = "test-only-runtime-password-'\\";
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42")
            .withDatabaseName("bank_db").withUsername("root").withPassword("test-only-migration-password")
            .withEnv("MYSQL_ROOT_HOST", "%")
            .withEnv("BANK_RUNTIME_DB_PASSWORD", RUNTIME_PASSWORD)
            .withCopyFileToContainer(MountableFile.forHostPath("ops/grants.sql"), "/opt/bank/grants.sql")
            .withCopyFileToContainer(MountableFile.forHostPath("ops/provision-runtime.sh"), "/opt/bank/provision-runtime.sh");
    static JdbcTemplate runtime;

    @BeforeAll
    static void setUp() throws Exception {
        MYSQL.start(); // No disabled-without-Docker condition: missing integration infrastructure is a failure.
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration").load().migrate();
        var provision = MYSQL.execInContainer("bash", "-c",
                "MYSQL_HOST=127.0.0.1 MYSQL_PWD=\"$MYSQL_ROOT_PASSWORD\" bash /opt/bank/provision-runtime.sh");
        assertThat(provision.getExitCode()).as(provision.getStderr()).isZero();
        runtime = new JdbcTemplate(new DriverManagerDataSource(MYSQL.getJdbcUrl(), "bank_runtime", RUNTIME_PASSWORD));
    }

    @AfterAll
    static void stopMySql() {
        MYSQL.stop();
    }

    /** #912, V6: a lock made before the actor columns existed takes them from its own event. */
    @Test
    void earlierLocksGetTheirActorsFromTheirEvents() {
        String url = MYSQL.getJdbcUrl().replace("/bank_db", "/bank_v5");
        new JdbcTemplate(new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()))
                .execute("CREATE DATABASE bank_v5");
        var flyway = Flyway.configure().dataSource(url, MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration");
        flyway.target("5").load().migrate();
        JdbcTemplate db = new JdbcTemplate(new DriverManagerDataSource(url, MYSQL.getUsername(), MYSQL.getPassword()));
        String lock = UUID.randomUUID().toString();
        String unlock = UUID.randomUUID().toString();
        db.update("INSERT INTO system_lock (status, reason, locked_at, released_at, lock_nonce, unlock_nonce)"
                + " VALUES ('RELEASED', 'drill', NOW(6), NOW(6), ?, ?)", lock, unlock);
        for (String[] event : new String[][] {{lock, "drill"}, {unlock, "drill over"}}) {
            db.update("INSERT INTO event_outbox (event_id, event_type, aggregate_id, envelope)"
                    + " VALUES (?, 'bank.security_lock_changed', 'SYSTEM', JSON_OBJECT('correlationId', ?, 'payload',"
                    + " JSON_OBJECT('verifierOrgId', 'org-1', 'reason', ?)))",
                    UUID.randomUUID().toString(), event[0], event[1]);
        }

        flyway.target("latest").load().migrate();

        assertThat(db.queryForMap("SELECT locked_by_org, unlocked_by_org, unlock_reason FROM system_lock"
                + " WHERE lock_nonce = ?", lock)).containsEntry("locked_by_org", "org-1")
                .containsEntry("unlocked_by_org", "org-1").containsEntry("unlock_reason", "drill over");
    }

    @Test
    void runsAsTheRestrictedRuntimeAccount() {
        assertThat(runtime.queryForObject("SELECT CURRENT_USER()", String.class)).isEqualTo("bank_runtime@%");
    }

    @Test
    void acceptsAValidDepositLock() {
        String entryId = insert(UUID.randomUUID().toString(), "LOCK_BUYER_DEPOSIT", "BUYER_DEPOSIT", null, null, null, "1500000.00");
        assertThat(runtime.queryForObject("SELECT amount FROM ledger_entry WHERE entry_id = ?", BigDecimal.class, entryId))
                .isEqualByComparingTo("1500000.00");
    }

    @Test
    void repositoryAppendsAnEntryAsTheRuntimeAccount() {
        String entryId = UUID.randomUUID().toString();
        Instant createdAt = Instant.parse("2026-10-27T03:00:00.123456Z");
        new JdbcLedgerEntryRepository(runtime).append(LedgerEntry.reconstitute(entryId, UUID.randomUUID().toString(),
                UUID.randomUUID().toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                EntryType.LOCK_MILESTONE, FundType.MILESTONE_PAYMENT, null, null,
                new Money(new BigDecimal("2500000.00")), createdAt));
        assertThat(runtime.queryForObject("SELECT amount FROM ledger_entry WHERE entry_id = ?", BigDecimal.class, entryId))
                .isEqualByComparingTo("2500000.00");
        assertThat(runtime.queryForObject("SELECT created_at FROM ledger_entry WHERE entry_id = ?",
                Timestamp.class, entryId).toInstant()).isEqualTo(createdAt);
    }

    /** The race path in the use case depends on this translation, which reads MySQL's constraint name. */
    @Test
    void repositoryTurnsARepeatedSourceEventIntoDuplicateLedgerEntry() {
        JdbcLedgerEntryRepository repository = new JdbcLedgerEntryRepository(runtime);
        LedgerEntry first = LedgerEntry.create(UUID.randomUUID().toString(), UUID.randomUUID().toString(), null,
                UUID.randomUUID().toString(), EntryType.LOCK_BUYER_DEPOSIT, FundType.BUYER_DEPOSIT, null, null,
                new Money(new BigDecimal("40000000.00")), Instant.parse("2026-10-27T03:00:00Z"));
        repository.append(first);
        LedgerEntry again = LedgerEntry.create(first.getSourceEventId(), first.getContractId(), null,
                first.getUserId(), first.getEntryType(), first.getFundType(), null, null, first.getAmount(),
                Instant.parse("2026-10-27T03:00:01Z"));

        assertThatThrownBy(() -> repository.append(again)).isInstanceOf(DuplicateLedgerEntryException.class);
        assertThat(repository.findBySourceEventId(first.getSourceEventId()))
                .hasValueSatisfying(found -> assertThat(found.getEntryId()).isEqualTo(first.getEntryId()));
    }

    @Test
    void rejectsADuplicateSourceEventId() {
        String sourceEventId = UUID.randomUUID().toString();
        insert(sourceEventId, "LOCK_BUYER_DEPOSIT", "BUYER_DEPOSIT", null, null, null, "100.00");
        assertThatThrownBy(() -> insert(sourceEventId, "LOCK_BUYER_DEPOSIT", "BUYER_DEPOSIT", null, null, null, "100.00"))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uk_ledger_source_event");
    }

    @Test
    void rejectsADuplicateRemedyLegId() {
        String decision = UUID.randomUUID().toString();
        String leg = UUID.randomUUID().toString();
        insert(UUID.randomUUID().toString(), "DEPOSIT_FORFEITURE", "SELLER_DEPOSIT", null, decision, leg, "100.00");
        assertThatThrownBy(() -> insert(UUID.randomUUID().toString(), "DEPOSIT_FORFEITURE", "SELLER_DEPOSIT", null, decision, leg, "100.00"))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uk_ledger_remedy_leg");
    }

    @Test
    void allowsManyLegsOfOneDecision() {
        String decision = UUID.randomUUID().toString();
        insert(UUID.randomUUID().toString(), "DEPOSIT_FORFEITURE", "SELLER_DEPOSIT", null, decision, UUID.randomUUID().toString(), "100.00");
        insert(UUID.randomUUID().toString(), "REFUND_TO_BUYER", "BUYER_DEPOSIT", null, decision, UUID.randomUUID().toString(), "100.00");
        assertThat(runtime.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE remedy_decision_id = ?", Integer.class, decision))
                .isEqualTo(2);
    }

    @Test
    void rejectsZeroAndNegativeAmounts() {
        for (String amount : new String[] {"0.00", "-0.01", "-100.00"}) {
            assertThatThrownBy(() -> insert(UUID.randomUUID().toString(), "LOCK_BUYER_DEPOSIT", "BUYER_DEPOSIT", null, null, null, amount))
                    .as(amount).isInstanceOf(DataAccessException.class).hasMessageContaining("chk_ledger_amount_positive");
        }
    }

    @Test
    void rejectsUnknownEntryAndFundTypes() {
        // An unknown value also breaks chk_ledger_entry_fund, and MySQL reports whichever check it evaluates first.
        assertThatThrownBy(() -> insert(UUID.randomUUID().toString(), "SEIZE_PENALTY", "BUYER_DEPOSIT", null, null, null, "1.00"))
                .isInstanceOf(DataAccessException.class).hasMessageMatching("(?s).*chk_ledger_entry_(type|fund).*");
        assertThatThrownBy(() -> insert(UUID.randomUUID().toString(), "REFUND_TO_BUYER", "PLATFORM_FEE", null, null, null, "1.00"))
                .isInstanceOf(DataAccessException.class).hasMessageMatching("(?s).*chk_ledger_(fund_type|entry_fund).*");
    }

    /** Domain and schema enforce the same rules independently; this catches one of them being changed alone. */
    @Test
    void schemaAcceptsExactlyWhatTheDomainAccepts() {
        for (EntryType type : EntryType.values()) {
            for (FundType fund : FundType.values()) {
                for (boolean withMilestone : new boolean[] {false, true}) {
                    for (boolean withRemedy : new boolean[] {false, true}) {
                        String milestone = withMilestone ? UUID.randomUUID().toString() : null;
                        String decision = withRemedy ? UUID.randomUUID().toString() : null;
                        String leg = withRemedy ? UUID.randomUUID().toString() : null;
                        boolean domainAccepts = accepts(() -> LedgerEntry.create(UUID.randomUUID().toString(),
                                UUID.randomUUID().toString(), milestone, UUID.randomUUID().toString(), type, fund,
                                decision, leg, new Money(new BigDecimal("1.00")), Instant.now()));
                        boolean schemaAccepts = accepts(() -> insert(UUID.randomUUID().toString(), type.name(),
                                fund.name(), milestone, decision, leg, "1.00"));
                        assertThat(schemaAccepts).as("%s / %s / milestone=%s / remedy=%s", type, fund,
                                withMilestone, withRemedy).isEqualTo(domainAccepts);
                    }
                }
            }
        }
    }

    private static boolean accepts(Runnable action) {
        try {
            action.run();
            return true;
        } catch (InvalidLedgerEntryException | DataAccessException e) {
            return false;
        }
    }

    @Test
    void rejectsARemedyDecisionWithoutALegAndViceVersa() {
        assertThatThrownBy(() -> insert(UUID.randomUUID().toString(), "REFUND_TO_BUYER", "BUYER_DEPOSIT", null, UUID.randomUUID().toString(), null, "1.00"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("chk_ledger_remedy_pair");
        assertThatThrownBy(() -> insert(UUID.randomUUID().toString(), "DEPOSIT_FORFEITURE", "SELLER_DEPOSIT", null, null, UUID.randomUUID().toString(), "1.00"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("chk_ledger_remedy_pair");
    }

    @Test
    void deniesUpdateAndDeleteToTheRuntimeAccount() {
        String entryId = insert(UUID.randomUUID().toString(), "LOCK_BUYER_DEPOSIT", "BUYER_DEPOSIT", null, null, null, "100.00");
        assertThatThrownBy(() -> runtime.update("UPDATE ledger_entry SET amount = 1.00 WHERE entry_id = ?", entryId))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("UPDATE command denied")
                .isInstanceOfSatisfying(SQLException.class, error -> assertThat(error.getErrorCode()).isEqualTo(1142));
        assertThatThrownBy(() -> runtime.update("DELETE FROM ledger_entry WHERE entry_id = ?", entryId))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("DELETE command denied")
                .isInstanceOfSatisfying(SQLException.class, error -> assertThat(error.getErrorCode()).isEqualTo(1142));
        assertThat(runtime.queryForObject("SELECT amount FROM ledger_entry WHERE entry_id = ?", BigDecimal.class, entryId))
                .isEqualByComparingTo("100.00");
    }

    @Test
    void marksAnOutboxEventPublishedAsTheRuntimeAccount() {
        String eventId = UUID.randomUUID().toString();
        runtime.update("""
                INSERT INTO event_outbox (event_id, event_type, aggregate_id, envelope)
                VALUES (?, 'bank.lock_completed', ?, '{}')
                """, eventId, UUID.randomUUID().toString());
        assertThat(runtime.update("UPDATE event_outbox SET status = 'PUBLISHED' WHERE event_id = ?", eventId))
                .isEqualTo(1);
        assertThat(runtime.queryForObject("SELECT status FROM event_outbox WHERE event_id = ?", String.class, eventId))
                .isEqualTo("PUBLISHED");
    }

    @Test
    void deniesSchemaChangesToTheRuntimeAccount() {
        assertThatThrownBy(() -> runtime.execute("ALTER TABLE ledger_entry DROP CHECK chk_ledger_amount_positive"))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("denied");
        assertThatThrownBy(() -> runtime.execute("TRUNCATE TABLE ledger_entry"))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("denied");
    }

    private static String insert(String sourceEventId, String entryType, String fundType, String milestoneId,
                                 String remedyDecisionId, String remedyLegId, String amount) {
        String entryId = UUID.randomUUID().toString();
        runtime.update("""
                INSERT INTO ledger_entry (entry_id, source_event_id, contract_id, milestone_id, user_id, entry_type,
                                          fund_type, remedy_decision_id, remedy_leg_id, amount)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                entryId, sourceEventId, UUID.randomUUID().toString(), milestoneId, UUID.randomUUID().toString(),
                entryType, fundType, remedyDecisionId, remedyLegId, new BigDecimal(amount));
        return entryId;
    }
}
