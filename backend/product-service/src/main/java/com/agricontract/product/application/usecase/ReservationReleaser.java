package com.agricontract.product.application.usecase;

import com.agricontract.product.common.exception.InventoryInvariantViolationException;
import com.agricontract.product.domain.model.Reservation;
import com.agricontract.product.domain.model.vo.ReservationStatus;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.ReservationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * -> RELEASED or TERMINATED plus the counter restore, shared by compensation release, the orphan reaper and the
 * withdrawn / activation_failed / terminated consumers. Must run inside the caller's transaction so status and
 * counter commit together and the quantity is restored exactly once. Seller-closed and PAUSED listings only get the
 * counter back (see releaseAvailable).
 */
@Component
@RequiredArgsConstructor
class ReservationReleaser {

    private final ListingRepository listingRepository;
    private final ReservationRepository reservationRepository;

    /** @return false if the reservation was no longer RESERVED (another release or a transition won) */
    boolean releaseReserved(Reservation reservation) {
        return release(reservation, ReservationStatus.RESERVED);
    }

    /**
     * RESERVED or SIGNED_RELEASABLE -> RELEASED; never from COMMITTED.
     *
     * @return false if the reservation was no longer in {@code from} (another release or a transition won)
     */
    boolean release(Reservation reservation, ReservationStatus from) {
        if (!from.canTransitionTo(ReservationStatus.RELEASED)) {
            throw new IllegalArgumentException("A " + from + " reservation cannot be released");
        }
        if (!reservationRepository.transition(reservation.getContractId(), from, ReservationStatus.RELEASED)) {
            return false;
        }
        restore(reservation, reservation.getReservedQuantity());
        return true;
    }

    /**
     * COMMITTED -> TERMINATED, giving back only {@code returned}; 0 ends the reservation without touching the listing.
     *
     * @return false if the reservation was no longer COMMITTED
     */
    boolean terminate(Reservation reservation, BigDecimal returned) {
        if (!reservationRepository.terminate(reservation.getContractId(), returned)) {
            return false;
        }
        if (returned.signum() > 0) {
            restore(reservation, returned);
        }
        return true;
    }

    private void restore(Reservation reservation, BigDecimal quantity) {
        if (!listingRepository.releaseAvailable(reservation.getListingId(), quantity)) {
            throw new InventoryInvariantViolationException("Restoring " + quantity
                    + " to listing " + reservation.getListingId().value() + " would exceed its offered quantity");
        }
    }
}
