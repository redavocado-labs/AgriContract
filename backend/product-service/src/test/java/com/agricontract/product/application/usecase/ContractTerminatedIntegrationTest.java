package com.agricontract.product.application.usecase;

import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.inbox.ProcessedEventStore;
import com.agricontract.product.application.dto.ReserveListingQuantityRequest;
import com.agricontract.product.application.exception.ReservationNotReadyException;
import com.agricontract.product.common.exception.ReservationConflictException;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.Reservation;
import com.agricontract.product.domain.model.vo.*;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.ReservationRepository;
import com.agricontract.product.infrastructure.config.ClockConfig;
import com.agricontract.product.infrastructure.messaging.ContractLifecycleConsumer;
import com.agricontract.product.infrastructure.messaging.ContractTerminatedConsumer;
import com.agricontract.product.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.product.infrastructure.persistence.mapper.ListingMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.PlotRegistryMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.ReservationMapperImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ProcessedContractEventRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ReservationRepositoryImpl;
import com.agricontract.product.testsupport.ContractEvents;
import com.agricontract.product.testsupport.GoodsFixtures;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * contract.terminated on real MySQL (design §8b.2, #820): the undelivered part of a COMMITTED reservation goes back to
 * the listing once per contract; everything else changes no stock.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ListingRepositoryImpl.class, ReservationRepositoryImpl.class, ProcessedContractEventRepositoryImpl.class,
        ListingMapperImpl.class, ReservationMapperImpl.class, PlotRegistryMapperImpl.class, ClockConfig.class,
        ReserveListingQuantityUseCaseImpl.class, ReservationReleaser.class,
        ApplyContractLifecycleEventUseCaseImpl.class, ApplyContractTerminatedUseCaseImpl.class,
        SpringTransactionRunner.class, ContractLifecycleConsumer.class, ContractTerminatedConsumer.class,
        EventEnvelopeCodec.class, ProcessedEventStore.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
@ExtendWith(OutputCaptureExtension.class)
class ContractTerminatedIntegrationTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    private static final ListingId LISTING_ID = new ListingId("c4ca4238-a0b9-4382-8dcc-509a6f75849b");
    private static final String CONTRACT = "8f14e45f-ceea-467a-9575-6b4a8a0f3c21";

    @Autowired private ReserveListingQuantityUseCase reserveUseCase;
    @Autowired private ContractLifecycleConsumer lifecycle;
    @Autowired private ContractTerminatedConsumer consumer;
    @Autowired private ListingRepository listingRepository;
    @Autowired private ReservationRepository reservationRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private String versionToken;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM processed_event");
        jdbcTemplate.update("DELETE FROM processed_contract_events");
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        PlotFixtures.insertRegistryEntry(jdbcTemplate, PlotFixtures.PLOT_ID, "seller-1");
        listingRepository.save(Listing.create(LISTING_ID, "seller-1", new ProductId("product-1"),
                "Ca phe Robusta", "https://cdn.test/cover.jpg", new BigDecimal("100"),
                new BigDecimal("10"), new BigDecimal("50000.00"), PlotFixtures.onePlot(), GoodsFixtures.coffeeGoods()));
        versionToken = listing().getVersionToken();
    }

    @ParameterizedTest
    @ValueSource(strings = {"MUTUAL_TERMINATION", "MUTUAL_REPLACEMENT", "TERMINATION_FOR_BREACH",
            "TERMINATION_FOR_FORCE_MAJEURE"})
    void undeliveredPart_goesBackToTheListing_andTheDeliveredPartStaysCounted(String type) {
        commit("40");

        deliver(UUID.randomUUID(), type, "25");

        assertState(ReservationStatus.TERMINATED, "25", "85");
        assertThat(listing().getStatus()).isEqualTo(ListingStatus.PARTIALLY_COMMITTED);
        // updateListing and reopenListing count from this sum: only the delivered 15 is still held
        assertThat(reservationRepository.sumUnreleasedQuantity(LISTING_ID)).isEqualByComparingTo("15");
    }

    @Test
    void nothingDelivered_makesTheListingAvailableAgain() {
        commit("40");

        deliver(UUID.randomUUID(), "MUTUAL_REPLACEMENT", "40");

        assertState(ReservationStatus.TERMINATED, "40", "100");
        assertThat(listing().getStatus()).isEqualTo(ListingStatus.AVAILABLE);
    }

    @Test
    void replayOrASecondEvent_returnsTheStockOnce(CapturedOutput output) {
        commit("40");
        UUID eventId = UUID.randomUUID();

        deliver(eventId, "MUTUAL_TERMINATION", "25");
        deliver(eventId, "MUTUAL_TERMINATION", "25");
        deliver(UUID.randomUUID(), "MUTUAL_TERMINATION", "10");

        assertState(ReservationStatus.TERMINATED, "25", "85");
        assertThat(output.getAll()).doesNotContain("alert=OPERATOR");
    }

    @Test
    void concurrentEventsOfOneContract_returnTheStockOnce() throws Exception {
        commit("40");
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<?>> runs = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                runs.add(pool.submit(() -> {
                    start.await();
                    deliver(UUID.randomUUID(), "MUTUAL_TERMINATION", "25");
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> run : runs) {
                run.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertState(ReservationStatus.TERMINATED, "25", "85");
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "missing"})
    void withoutUndeliveredQuantity_theReservationEnds_andNothingIsReturned(String quantity) {
        commit("40");

        deliver(UUID.randomUUID(), "TERMINATION_FOR_BREACH", quantity.equals("missing") ? null : quantity);

        assertState(ReservationStatus.TERMINATED, "0", "60");
        assertThat(reservationRepository.sumUnreleasedQuantity(LISTING_ID)).isEqualByComparingTo("40");
    }

    @ParameterizedTest
    @ValueSource(strings = {"WITHDRAW_OFFER", "ACTIVATION_FAILURE"})
    void typesReleasedByTheirOwnEvent_areIgnored(String type, CapturedOutput output) {
        commit("40");

        deliver(UUID.randomUUID(), type, "40");

        assertState(ReservationStatus.COMMITTED, "0", "60");
        assertThat(output.getAll()).doesNotContain("alert=OPERATOR");
    }

    @Test
    void moreThanReserved_isAlerted_andReturnsNothing(CapturedOutput output) {
        commit("40");

        deliver(UUID.randomUUID(), "MUTUAL_TERMINATION", "40.001");

        assertState(ReservationStatus.COMMITTED, "0", "60");
        assertThat(output.getAll()).contains("event=contract_terminated_exceeds_reservation alert=OPERATOR");
    }

    @Test
    void soldOutListing_opensAgain() {
        commit("100");
        assertThat(listing().getCloseReason()).isEqualTo(CloseReason.INVENTORY_EXHAUSTED);

        deliver(UUID.randomUUID(), "MUTUAL_TERMINATION", "30");

        assertState(ReservationStatus.TERMINATED, "30", "30");
        assertThat(listing().getStatus()).isEqualTo(ListingStatus.PARTIALLY_COMMITTED);
        assertThat(listing().getCloseReason()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"CLOSED,SELLER_CLOSED", "PAUSED,"})
    void sellerClosedOrPausedListing_getsTheCounterBackOnly(String status, String closeReason) {
        commit("40");
        jdbcTemplate.update("UPDATE listings SET status = ?, close_reason = ? WHERE listing_id = ?", status,
                closeReason, LISTING_ID.value());

        deliver(UUID.randomUUID(), "MUTUAL_TERMINATION", "25");

        assertState(ReservationStatus.TERMINATED, "25", "85");
        assertThat(listing().getStatus()).isEqualTo(ListingStatus.valueOf(status));
    }

    @Test
    void terminatedBeforeActivatedIsApplied_isRetried_thenAppliesInOrder() {
        reserve("40");
        UUID eventId = UUID.randomUUID();

        assertThatThrownBy(() -> deliver(eventId, "MUTUAL_TERMINATION", "25"))
                .isInstanceOf(ReservationNotReadyException.class);
        assertState(ReservationStatus.RESERVED, "0", "60");

        signAndActivate("40");
        deliver(eventId, "MUTUAL_TERMINATION", "25");

        assertState(ReservationStatus.TERMINATED, "25", "85");
    }

    @Test
    void releasedOrMissingReservation_isAlerted(CapturedOutput output) {
        deliver(UUID.randomUUID(), "MUTUAL_TERMINATION", "25");
        assertThat(output.getAll()).contains("event=contract_terminated_without_reservation alert=OPERATOR");

        reserve("40");
        lifecycle.onContractWithdrawn(ContractEvents.inventory(UUID.randomUUID(), "contract.withdrawn",
                "withdrawnAt", CONTRACT, LISTING_ID.value(), "40"));
        deliver(UUID.randomUUID(), "MUTUAL_TERMINATION", "25");

        assertState(ReservationStatus.RELEASED, "0", "100");
        assertThat(output.getAll()).contains("event=contract_terminated_after_release alert=OPERATOR");
    }

    @Test
    void lateLifecycleEventsAndAReserveReplay_neverReviveATerminatedReservation(CapturedOutput output) {
        commit("40");
        deliver(UUID.randomUUID(), "MUTUAL_TERMINATION", "25");

        signAndActivate("40");
        assertThat(output.getAll()).doesNotContain("alert=OPERATOR");
        lifecycle.onContractActivationFailed(ContractEvents.inventory(UUID.randomUUID(),
                "contract.activation_failed", "activationFailedAt", CONTRACT, LISTING_ID.value(), "40"));
        assertThat(output.getAll()).contains("event=contract_activation_failed_after_commit alert=OPERATOR");
        assertThatThrownBy(() -> reserve("40")).isInstanceOf(ReservationConflictException.class);

        assertState(ReservationStatus.TERMINATED, "25", "85");
    }

    // ---------- helpers ----------

    private void commit(String quantity) {
        reserve(quantity);
        signAndActivate(quantity);
    }

    private void reserve(String quantity) {
        reserveUseCase.execute(new ReserveListingQuantityRequest(CONTRACT, LISTING_ID.value(),
                new BigDecimal(quantity), versionToken));
    }

    private void signAndActivate(String quantity) {
        lifecycle.onContractSigned(ContractEvents.signed(UUID.randomUUID(), CONTRACT, LISTING_ID.value(), quantity));
        lifecycle.onContractActivated(ContractEvents.inventory(UUID.randomUUID(), "contract.activated",
                "activatedAt", CONTRACT, LISTING_ID.value(), quantity));
    }

    private void deliver(UUID eventId, String terminationType, String undeliveredQuantity) {
        consumer.onContractTerminated(
                ContractEvents.terminated(eventId, CONTRACT, terminationType, undeliveredQuantity));
    }

    private void assertState(ReservationStatus status, String returned, String available) {
        Reservation reservation = reservationRepository.findByContractId(new ContractId(CONTRACT)).orElseThrow();
        assertThat(reservation.getStatus()).isEqualTo(status);
        assertThat(reservation.getReturnedQuantity()).isEqualByComparingTo(returned);
        assertThat(listing().getQuantityAvailable()).isEqualByComparingTo(available);
    }

    private Listing listing() {
        return listingRepository.findById(LISTING_ID).orElseThrow();
    }
}
