package com.agricontract.contract.application.usecase;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.CoffeeContractView;
import com.agricontract.contract.application.dto.ListingReservation;
import com.agricontract.contract.application.dto.ListingResponse;
import com.agricontract.contract.application.dto.ReplacementCommand;
import com.agricontract.contract.application.dto.ReplacementView;
import com.agricontract.contract.application.dto.UserInfo;
import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.application.exception.IdempotencyKeyReusedException;
import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.IdempotencyStore;
import com.agricontract.contract.application.port.ListingPort;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.port.UserPort;
import com.agricontract.contract.application.service.ReplacementGuard;
import com.agricontract.contract.application.service.ReservationCompensation;
import com.agricontract.contract.application.service.SignerEligibility;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.replacement.ReplacementProposal;
import com.agricontract.contract.domain.model.replacement.ReplacementRules;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.terms.CoffeeGoodsTerms;
import com.agricontract.contract.domain.model.terms.ContractTemplateProfile;
import com.agricontract.contract.domain.model.terms.ContractTermsRules;
import com.agricontract.contract.domain.model.terms.ContractTermsSnapshot;
import com.agricontract.contract.domain.model.terms.InvalidContractTermsException;
import com.agricontract.contract.domain.model.terms.MilestoneTerm;
import com.agricontract.contract.domain.model.terms.TermsCanonicalizer;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.ReplacementProposalRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * MUTUAL_REPLACEMENT proposal and confirmation (D128, milestone-escrow 6.6).
 *
 * <p>Propose creates the replacement draft the way createContract creates an offer: refusals the request alone can
 * cause first, then the old contract's guard (read only), then reads (listing at its current version, both profiles,
 * goods snapshot), then the reservation under a new contractId, then one transaction under the old contract's row lock
 * that checks the guard and the proposal rules again and stores the draft, the proposal, contract.created and the mail to the other party. If that
 * transaction does not commit, the reservation is given back. Either party may propose; the listing must be the old
 * contract's. The old contract keeps running meanwhile.
 *
 * <p>Confirm is the other party's consent and opens signing of the draft; the guard is checked again, and once more at
 * the second signature (VerifyOtpAndSignUseCase), the commit point.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReplacementUseCases {
    static final String PROPOSE = "PROPOSE_REPLACEMENT";
    static final String CONFIRM = "CONFIRM_REPLACEMENT";
    private static final int MAX_QUANTITY_SCALE = 3;

    private final ContractRepository contracts;
    private final ReplacementProposalRepository proposals;
    private final ReplacementGuard guard;
    private final ListingPort listingPort;
    private final UserPort userPort;
    private final ReservationCompensation compensation;
    private final SignerEligibility eligibility;
    private final ContractEventPublisher events;
    private final TermsCanonicalizer canonicalizer;
    private final ContractTermsRules rules;
    private final ContractTemplateProfile currentTemplate;
    private final IdempotencyStore idempotencyStore;
    private final TransactionRunner transactions;
    private final VietnamBusinessDays calendar;
    private final Clock clock;

    /** Result of propose; replayed when an earlier request with this Idempotency-Key created the draft. */
    public record Result(CoffeeContractView draft, boolean replayed) {
    }

    public Result propose(ReplacementCommand command) {
        if (command.listingId() == null || command.terms() == null) {
            throw new InvalidContractTermsException("listingId and terms are required");
        }
        rules.validateNegotiated(command.terms());
        BigDecimal requestedQuantity = requestedQuantity(command);
        String requestHash = CanonicalTerms.sha256(command.contractId() + "\n" + command.listingId() + "\n"
                + canonicalizer.canonicalInputJson(command.terms()));

        Contract old = contracts.findById(new ContractId(command.contractId()))
                .orElseThrow(() -> new ContractNotFoundException(command.contractId()));
        SignerRole role = party(old, command.actorId());
        Optional<IdempotencyStore.Outcome> seen = transactions.inTransaction(() -> idempotencyStore.lookup(
                command.actorId(), PROPOSE, command.idempotencyKey(), requestHash));
        if (seen.isPresent()) {
            return replay(command, seen.get());
        }
        if (!command.listingId().equals(old.getListingId())) {
            throw new InvalidContractTermsException("A replacement keeps the listing of the contract it replaces ("
                    + old.getListingId() + ")");
        }
        // Fail fast before holding any listing quantity; checked again under the row lock below.
        transactions.inTransaction(() -> {
            guard.requireReplaceable(old, now());
            ReplacementRules.nextProposalNumber(role, proposals.findByContractId(command.contractId()), now());
            return null;
        });
        eligibility.requireMayOffer(profile(command.actorId(), role.name()));

        ListingResponse listing = listingPort.getListing(old.getListingId());
        if (!old.getSellerId().equals(listing.sellerId())) {
            throw new ContractConflictException("LISTING_STATE_CONFLICT",
                    "The listing no longer belongs to the seller of this contract.");
        }
        String token = listing.listingVersionToken();
        UserInfo buyer = profile(old.getBuyerId(), "BUYER");
        UserInfo seller = profile(old.getSellerId(), "SELLER");
        CoffeeGoodsTerms goods = listingPort.contractSnapshot(old.getListingId(), token);
        if (goods == null || goods.listingId() == null || !goods.listingId().toString().equals(old.getListingId())) {
            throw new ContractConflictException("LISTING_STATE_CONFLICT",
                    "product-service returned goods terms of another listing; try again.");
        }
        CanonicalTerms terms = CanonicalTerms.of(
                ContractTermsSnapshot.assemble(command.terms(), goods, currentTemplate, rules), canonicalizer);

        String draftId = UUID.randomUUID().toString();
        ListingReservation reservation;
        try {
            reservation = listingPort.reserve(draftId, old.getListingId(), requestedQuantity, token);
        } catch (ContractConflictException refused) {
            throw refused;
        } catch (RuntimeException unknownOutcome) {
            compensation.release(draftId, old.getListingId(), requestedQuantity);
            throw unknownOutcome;
        }
        try {
            requireReservation(reservation, draftId, old.getListingId(), requestedQuantity);
            CoffeeContractView view = transactions.inTransaction(() -> store(command, requestHash, role, draftId,
                    terms, buyer, seller));
            log.info("event=replacement_proposed contractId={} draftId={} party={} reserved={}",
                    command.contractId(), draftId, role, requestedQuantity);
            return new Result(view, false);
        } catch (ConcurrentPropose raced) {
            compensation.release(draftId, old.getListingId(), requestedQuantity);
            return replay(command, raced.outcome);
        } catch (RuntimeException failed) {
            compensation.release(draftId, old.getListingId(), requestedQuantity);
            throw failed;
        }
    }

    private CoffeeContractView store(ReplacementCommand command, String requestHash, SignerRole role, String draftId,
                                     CanonicalTerms terms, UserInfo buyer, UserInfo seller) {
        Contract old = lock(command.contractId());
        Instant now = now();
        guard.requireReplaceable(old, now);
        int number = ReplacementRules.nextProposalNumber(role, proposals.findByContractId(command.contractId()), now);
        IdempotencyStore.Outcome outcome = idempotencyStore.claim(command.actorId(), PROPOSE,
                command.idempotencyKey(), requestHash);
        if (outcome != IdempotencyStore.Outcome.FIRST) {
            throw new ConcurrentPropose(outcome);
        }
        Contract draft = Contract.offerReplacement(new ContractId(draftId), old, buyer.organizationName(),
                seller.organizationName(), buyer.email(), seller.email(), terms);
        contracts.save(draft);
        ReplacementProposal proposal = new ReplacementProposal(draftId, command.contractId(), role, now,
                calendar.deadline(now, ReplacementProposal.VALID_BUSINESS_DAYS), number, null, null);
        proposals.insert(proposal);
        events.contractCreated(draft, now);
        events.mutualReplacementProposedRequested(old, proposal);
        idempotencyStore.recordResult(command.actorId(), PROPOSE, command.idempotencyKey(), draftId);
        return draftView(draft, now);
    }

    public void confirm(ReplacementCommand command) {
        transactions.inTransaction(() -> {
            Contract old = lock(command.contractId());
            SignerRole role = party(old, command.actorId());
            IdempotencyStore.Outcome outcome = idempotencyStore.claim(command.actorId(), CONFIRM,
                    command.idempotencyKey(), CanonicalTerms.sha256(command.contractId()));
            if (outcome == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (outcome == IdempotencyStore.Outcome.REPLAY) {
                return null;
            }
            Instant now = now();
            guard.requireReplaceable(old, now);
            Optional<ReplacementProposal> open = ReplacementRules.confirmable(role,
                    proposals.findByContractId(command.contractId()), now);
            if (open.isEmpty()) {
                log.info("event=replacement_confirm_repeated contractId={} party={}", command.contractId(), role);
                return null;
            }
            proposals.markConfirmed(open.get().confirmed(now));
            log.info("event=replacement_confirmed contractId={} draftId={} party={}", command.contractId(),
                    open.get().replacementContractId(), role);
            return null;
        });
    }

    private Result replay(ReplacementCommand command, IdempotencyStore.Outcome outcome) {
        if (outcome == IdempotencyStore.Outcome.CONFLICT) {
            throw new IdempotencyKeyReusedException();
        }
        String draftId = idempotencyStore.resultOf(command.actorId(), PROPOSE, command.idempotencyKey())
                .orElseThrow(() -> new IllegalStateException("Replacement " + command.idempotencyKey()
                        + " was recorded without its draft"));
        Contract draft = contracts.findById(new ContractId(draftId))
                .orElseThrow(() -> new IllegalStateException("Draft " + draftId + " is missing"));
        return new Result(draftView(draft, now()), true);
    }

    /** The draft as GET shows it (#942): an OFFERED draft carries replacesContractId and has no proposals of its own. */
    private static CoffeeContractView draftView(Contract draft, Instant now) {
        return CoffeeContractView.from(draft).withReplacement(ReplacementView.of(draft, List.of(), now));
    }

    private Contract lock(String contractId) {
        return contracts.findByIdForUpdate(new ContractId(contractId))
                .orElseThrow(() -> new ContractNotFoundException(contractId));
    }

    private static SignerRole party(Contract contract, String actorId) {
        return contract.roleOf(actorId).orElseThrow(() ->
                new UnauthorizedContractAccessException("This user is not a party of this contract."));
    }

    private UserInfo profile(String userId, String role) {
        UserInfo user = userPort.findUser(userId).orElseThrow(() -> new ContractConflictException(
                "PARTY_PROFILE_NOT_FOUND", "No " + role + " profile was found for this replacement."));
        if (user.email() == null || user.email().isBlank()
                || user.organizationName() == null || user.organizationName().isBlank()) {
            throw new ContractConflictException("PARTY_PROFILE_INCOMPLETE",
                    "The " + role + " profile has no email or organization name to put on the contract.");
        }
        return user;
    }

    private static BigDecimal requestedQuantity(ReplacementCommand command) {
        BigDecimal total = command.terms().milestoneSchedule().stream()
                .map(MilestoneTerm::committedQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.stripTrailingZeros().scale() > MAX_QUANTITY_SCALE) {
            throw new InvalidContractTermsException("committedQuantity allows at most " + MAX_QUANTITY_SCALE
                    + " decimal places (kg)");
        }
        return total;
    }

    private static void requireReservation(ListingReservation reservation, String draftId, String listingId,
                                           BigDecimal quantity) {
        if (reservation == null || !draftId.equals(reservation.contractId())
                || !listingId.equals(reservation.listingId()) || reservation.reservedQuantity() == null
                || reservation.reservedQuantity().compareTo(quantity) != 0
                || !"RESERVED".equals(reservation.state())) {
            throw new IllegalStateException("product-service answered reservation " + reservation + " for draft "
                    + draftId + ", expected RESERVED " + quantity + " kg");
        }
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }

    /** Thrown inside the transaction to roll it back when the same key committed concurrently. */
    private static final class ConcurrentPropose extends RuntimeException {
        private final transient IdempotencyStore.Outcome outcome;

        private ConcurrentPropose(IdempotencyStore.Outcome outcome) {
            super(null, null, false, false);
            this.outcome = outcome;
        }
    }
}
