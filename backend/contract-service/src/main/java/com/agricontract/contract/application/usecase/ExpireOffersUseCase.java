package com.agricontract.contract.application.usecase;

import com.agricontract.contract.domain.model.history.ContractMoment;
import com.agricontract.contract.domain.repository.ContractMomentRepository;
import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.OtpChallengeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * D139: an offer without both signatures at offerExpiresAt is withdrawn by the system, with the records of
 * WITHDRAW_OFFER: contract.withdrawn gives the listing quantity back, contract.terminated has requestedBy SYSTEM, and
 * both parties are mailed. One offer per transaction, re-checked under the contract row lock that a signature and a
 * terms change take: whichever runs first wins. A replacement draft lapses with its proposal instead (D128).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExpireOffersUseCase {
    private static final int BATCH = 100;

    private final ContractRepository contracts;
    private final OtpChallengeRepository challenges;
    private final ContractEventPublisher events;
    private final ContractMomentRepository moments;
    private final TransactionRunner transactions;
    private final Clock clock;

    /** Returns how many offers were withdrawn. */
    public int execute() {
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        List<String> candidates = contracts.findExpiredOfferIds(now, BATCH);
        int handled = 0;
        for (String contractId : candidates) {
            try {
                if (Boolean.TRUE.equals(transactions.inTransaction(() -> expireOne(contractId, now)))) {
                    handled++;
                }
            } catch (RuntimeException e) {
                log.error("event=offer_expiry_failed contractId={} reason={}", contractId, e.getMessage(), e);
            }
        }
        return handled;
    }

    private boolean expireOne(String contractId, Instant now) {
        Contract contract = contracts.findByIdForUpdate(new ContractId(contractId)).orElse(null);
        if (contract == null || !contract.isOfferExpired(now)) {
            return false; // Signed, withdrawn or revised since the scan.
        }
        contract.expireOffer(now);
        contracts.save(contract);
        int killed = challenges.expireAllUsable(contractId, now);
        moments.append(ContractMoment.ended(contractId, ContractMoment.Type.WITHDRAWN, null, now));
        events.contractWithdrawn(contract, now);
        events.offerWithdrawnTerminated(contract, null, now);
        events.offerWithdrawnNoticeRequested(contract, null, now);
        log.info("event=offer_expired contractId={} expiredAt={} otpKilled={}", contractId,
                contract.getOfferExpiresAt(), killed);
        return true;
    }
}
