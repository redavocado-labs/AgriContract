package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ContractTerminatedCommand;
import com.agricontract.product.application.exception.ReservationNotReadyException;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.domain.model.Reservation;
import com.agricontract.product.domain.model.vo.ContractId;
import com.agricontract.product.domain.model.vo.ContractLifecycleEventType;
import com.agricontract.product.domain.repository.ProcessedContractEventRepository;
import com.agricontract.product.domain.repository.ReservationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * contract.terminated gives the undelivered quantity of a COMMITTED reservation back to the listing (design §8b.2,
 * #820): COMMITTED -> TERMINATED with the returned quantity, at most once per contract. Without undeliveredQuantity the
 * reservation still ends, and nothing is returned. More than was reserved is an inventory incident: logged and
 * alerted, nothing changes. Runs in the consumer's transaction, which has claimed the eventId.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApplyContractTerminatedUseCaseImpl implements ApplyContractTerminatedUseCase {

    private final ReservationRepository reservationRepository;
    private final ProcessedContractEventRepository processedContractEventRepository;
    private final ReservationReleaser reservationReleaser;
    private final TransactionRunner transactionRunner;

    @Override
    public void execute(ContractTerminatedCommand command) {
        if (!command.terminationType().endsCommittedReservation()) {
            log.debug("contract.terminated {} for contract {} is {}: released by its own event", command.eventId(),
                    command.contractId(), command.terminationType());
            return;
        }
        transactionRunner.inTransaction(() -> apply(command));
    }

    private void apply(ContractTerminatedCommand command) {
        ContractId contractId = new ContractId(command.contractId());
        // lock before recording, same order as the other lifecycle events
        Optional<Reservation> locked = reservationRepository.lockByContractId(contractId);
        if (locked.isEmpty()) {
            incident(command, "without_reservation", null);
        } else {
            Reservation reservation = locked.get();
            switch (reservation.getStatus()) {
                case COMMITTED -> terminate(command, reservation);
                case TERMINATED -> log.info("contract.terminated {} for contract {}: reservation already TERMINATED,"
                        + " nothing to do", command.eventId(), contractId.value());
                // contract.signed / contract.activated are still in flight on their own queues
                case RESERVED, SIGNED_RELEASABLE -> throw new ReservationNotReadyException(
                        "contract.terminated for contract " + contractId.value()
                                + " before contract.activated was applied");
                case RELEASED -> incident(command, "after_release", reservation);
            }
        }
        processedContractEventRepository.record(command.eventId(), ContractLifecycleEventType.CONTRACT_TERMINATED,
                contractId);
    }

    private void terminate(ContractTerminatedCommand command, Reservation reservation) {
        BigDecimal returned = command.undeliveredQuantity() == null ? BigDecimal.ZERO : command.undeliveredQuantity();
        if (returned.compareTo(reservation.getReservedQuantity()) > 0) {
            incident(command, "exceeds_reservation", reservation);
            return;
        }
        // the row is locked, so the conditional transition cannot lose a race here
        if (!reservationReleaser.terminate(reservation, returned)) {
            throw new IllegalStateException("Reservation " + reservation.getContractId().value()
                    + " changed under its row lock");
        }
        log.info("Terminated reservation for contract {}: {} of {} returned to listing {} ({} {})",
                reservation.getContractId().value(), returned, reservation.getReservedQuantity(),
                reservation.getListingId().value(), command.terminationType(), command.eventId());
    }

    private static void incident(ContractTerminatedCommand command, String what, Reservation reservation) {
        log.error("event=contract_terminated_{} alert=OPERATOR contractId={} eventId={} undeliveredQuantity={}"
                        + " reservedQuantity={} status={}: resolve as an inventory incident", what,
                command.contractId(), command.eventId(), command.undeliveredQuantity(),
                reservation == null ? null : reservation.getReservedQuantity(),
                reservation == null ? null : reservation.getStatus());
    }
}
