package com.agricontract.escrow.application.usecase;

import com.agricontract.escrow.application.dto.StatementLedgerEntry;
import com.agricontract.escrow.application.dto.StatementLine;
import com.agricontract.escrow.application.dto.StatementLine.Direction;
import com.agricontract.escrow.application.port.BankLedgerReader;
import com.agricontract.escrow.domain.repository.EscrowContractRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** D121: the buyer lost a 50 million deposit to the seller; the bank booked the forfeiture under the seller (D86). */
class ListParticipantStatementUseCaseTest {

    private static final UUID BUYER = UUID.randomUUID();
    private static final UUID SELLER = UUID.randomUUID();
    private static final UUID CONTRACT = UUID.randomUUID();
    private static final Instant FROM = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2027-01-01T00:00:00Z");

    private final StatementLedgerEntry buyerLock = entry("2026-12-02T03:00:00Z", BUYER, "LOCK_BUYER_DEPOSIT", "50000000.00");
    private final StatementLedgerEntry sellerLock = entry("2026-12-03T03:00:00Z", SELLER, "LOCK_SELLER_DEPOSIT", "20000000.00");
    private final StatementLedgerEntry forfeiture = entry("2026-12-10T03:00:00Z", SELLER, "DEPOSIT_FORFEITURE", "50000000.00");
    private final StatementLedgerEntry sellerRefund = entry("2026-12-11T03:00:00Z", SELLER, "RELEASE_TO_SELLER", "20000000.00");

    private final BankLedgerReader ledger = mock(BankLedgerReader.class);
    private final EscrowContractRepository contracts = mock(EscrowContractRepository.class);
    private final ListParticipantStatementUseCase statement = new ListParticipantStatementUseCase(ledger, contracts, Clock.systemUTC());

    @BeforeEach
    void ledgerOfTheContract() {
        when(ledger.entriesOfParticipant(BUYER, FROM, TO)).thenReturn(List.of(buyerLock));
        when(ledger.entriesOfParticipant(SELLER, FROM, TO)).thenReturn(List.of(sellerRefund, forfeiture, sellerLock));
        when(ledger.entriesOfContract(CONTRACT, FROM, TO))
                .thenReturn(List.of(buyerLock, sellerLock, forfeiture, sellerRefund));
    }

    @Test
    void theBuyerSeesTheForfeitureLeaveAndNothingElseOfTheSeller() {
        when(contracts.findWithSeizurePaidToOther(BUYER.toString())).thenReturn(List.of(CONTRACT.toString()));

        assertThat(statement.execute(BUYER, FROM, TO)).extracting(StatementLine::entry, StatementLine::direction)
                .containsExactly(tuple(buyerLock, Direction.LOCKED), tuple(forfeiture, Direction.OUT));
    }

    @Test
    void theSellerSeesTheSameForfeitureArriveOnce_oldestFirst() {
        // Also listed for a contract where the seller lost something else: its own rows must not come twice.
        when(contracts.findWithSeizurePaidToOther(SELLER.toString())).thenReturn(List.of(CONTRACT.toString()));

        assertThat(statement.execute(SELLER, FROM, TO)).extracting(StatementLine::entry, StatementLine::direction)
                .containsExactly(tuple(sellerLock, Direction.LOCKED), tuple(forfeiture, Direction.IN),
                        tuple(sellerRefund, Direction.IN));
    }

    @Test
    void aPageWithOneEndOutsideTheDefaultRangeIsEmpty_andBankIsNotAsked() {
        assertThat(statement.page(BUYER, null, null, Instant.now().plusSeconds(3600), null, 0, 20).content()).isEmpty();
        assertThat(statement.page(BUYER, null, null, null, Instant.parse("2025-12-31T00:00:00Z"), 0, 20).content())
                .isEmpty();
        verify(ledger, never()).entriesOfParticipant(any(), any(), any());
    }

    @Test
    void someoneWithNoSeizedContractReadsNoContractLedger() {
        UUID stranger = UUID.randomUUID();

        assertThat(statement.execute(stranger, FROM, TO)).isEmpty();
        verify(ledger, never()).entriesOfContract(any(), any(), any());
    }

    private static StatementLedgerEntry entry(String at, UUID user, String type, String amount) {
        return new StatementLedgerEntry(UUID.randomUUID(), Instant.parse(at), CONTRACT, null, user, type,
                "BUYER_DEPOSIT", new BigDecimal(amount), null);
    }
}
