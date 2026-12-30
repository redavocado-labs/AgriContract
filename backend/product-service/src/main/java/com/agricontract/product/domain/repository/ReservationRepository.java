package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.Reservation;
import com.agricontract.product.domain.model.vo.ContractId;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.model.vo.OrphanCandidate;
import com.agricontract.product.domain.model.vo.ReservationStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface ReservationRepository {

    /**
     * Insert only — a second reservation for the same contractId violates the unique key
     * and surfaces as {@link com.agricontract.product.common.exception.WriteConflictException}.
     */
    Reservation create(Reservation reservation);

    Optional<Reservation> findByContractId(ContractId contractId);

    /**
     * Reads and row-locks the reservation until the caller's transaction ends. The orphan reaper and the
     * contract.created consumer both lock it first, so they never decide on the same reservation concurrently.
     */
    Optional<Reservation> lockByContractId(ContractId contractId);

    /**
     * Orphan candidates (design §8b.2): still RESERVED, created before {@code createdBefore}, and no
     * contract.created recorded in the dedup store. Ordered by createdAt then contractId, at most {@code limit},
     * starting after {@code after} ({@code null} for the first page).
     */
    List<OrphanCandidate> findOrphanCandidates(Instant createdBefore, OrphanCandidate after, int limit);

    /**
     * Conditional transition: applies only while the row is still in {@code expected}, so replayed
     * events or concurrent workers move a reservation (and restore inventory) at most once.
     *
     * @return true if this call performed the transition
     */
    boolean transition(ContractId contractId, ReservationStatus expected, ReservationStatus target);

    /**
     * COMMITTED -> TERMINATED, keeping the quantity given back to the listing (contract.terminated, #820). Conditional
     * like {@link #transition}, so it applies at most once per contract.
     *
     * @return true if this call performed the transition
     */
    boolean terminate(ContractId contractId, BigDecimal returnedQuantity);

    /**
     * Open reservations per listing (listSellerListings reservedOffers, #901): RESERVED or SIGNED_RELEASABLE, the
     * offers still in progress. A listing without any is left out of the map.
     */
    Map<ListingId, Long> countOpenByListing(Collection<ListingId> listingIds);

    /**
     * What the listing's reservations still hold: every reservation that is not RELEASED, minus what a TERMINATED one
     * gave back; 0 if none.
     */
    BigDecimal sumUnreleasedQuantity(ListingId listingId);
}
