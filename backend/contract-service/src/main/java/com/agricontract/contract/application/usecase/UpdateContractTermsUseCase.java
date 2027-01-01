package com.agricontract.contract.application.usecase;

import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.history.TermsRevision;
import com.agricontract.contract.domain.repository.TermsRevisionRepository;
import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.dto.CoffeeContractView;
import com.agricontract.contract.application.dto.UpdateContractTermsCommand;
import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.application.exception.IdempotencyKeyReusedException;
import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.IdempotencyStore;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.terms.ContractTemplateProfile;
import com.agricontract.contract.domain.model.terms.ContractTermsRules;
import com.agricontract.contract.domain.model.terms.ContractTermsSnapshot;
import com.agricontract.contract.domain.model.terms.TermsCanonicalizer;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.repository.ContractRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * PATCH /api/v1/contracts/{id}/terms (#93). The idempotency claim, the new terms and the contract row commit in
 * one transaction: if anything fails, the key is not consumed and the caller can retry.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UpdateContractTermsUseCase {
    static final String OPERATION = "UPDATE_CONTRACT_TERMS";

    private final ContractRepository contractRepository;
    private final IdempotencyStore idempotencyStore;
    private final TermsCanonicalizer canonicalizer;
    private final ContractTermsRules rules;
    private final ContractTemplateProfile currentTemplate;
    private final TransactionRunner transactions;
    private final VietnamBusinessDays calendar;
    private final ContractEventPublisher events;
    private final TermsRevisionRepository revisions;
    private final Clock clock;

    public CoffeeContractView execute(UpdateContractTermsCommand command) {
        return transactions.inTransaction(() -> update(command));
    }

    private CoffeeContractView update(UpdateContractTermsCommand command) {
        // Lock first, before any other read: the first signature only inserts a signature row and does not bump the
        // contract version, so the freeze check below must see the signatures committed by a signer who held this
        // lock (same lock as VerifyOtpAndSignUseCase). A read before the lock would fix the snapshot too early.
        Contract contract = contractRepository.findByIdForUpdate(new ContractId(command.contractId()))
                .orElseThrow(() -> new ContractNotFoundException(command.contractId()));

        String requestHash = CanonicalTerms.sha256(command.contractId() + "\n" + canonicalizer.canonicalInputJson(command.terms()));
        IdempotencyStore.Outcome outcome = idempotencyStore.claim(command.actorId(), OPERATION,
                command.idempotencyKey(), requestHash);
        if (outcome == IdempotencyStore.Outcome.CONFLICT) {
            throw new IdempotencyKeyReusedException();
        }

        if (!command.actorId().equals(contract.getBuyerId()) && !command.actorId().equals(contract.getSellerId())) {
            throw new UnauthorizedContractAccessException("This user doesn't have right to access.");
        }
        if (outcome == IdempotencyStore.Outcome.REPLAY) {
            log.info("Replayed terms update {} for contract {}", command.idempotencyKey(), command.contractId());
            return CoffeeContractView.from(contract);
        }
        if (contract.getCoffeeTerms() == null) {
            throw new ContractConflictException(ContractConflictException.LEGACY_TERMS,
                    "This contract has no coffee terms; create a new offer instead.");
        }

        // goodsTerms stay as frozen at offer time; the template is the current one (a revision always re-signs).
        ContractTermsSnapshot revised = ContractTermsSnapshot.assemble(command.terms(),
                contract.getCoffeeTerms().snapshot().goodsTerms(), currentTemplate, rules);
        CanonicalTerms previous = contract.getCoffeeTerms();
        contract.reviseCoffeeTerms(command.actorId(), CanonicalTerms.of(revised, canonicalizer));
        // D139: every terms change, by either party, restarts the offer's validity.
        contract.openOfferUntil(calendar.deadline(Instant.now(clock), contract.getOfferValidityBusinessDays()));
        contractRepository.save(contract);
        SignerRole revisedBy = contract.roleOf(command.actorId()).orElseThrow();
        Instant revisedAt = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        revisions.append(new TermsRevision(command.contractId(), contract.getTermsVersion(), revisedBy, revisedAt,
                previous.canonicalJson(), contract.getCoffeeTerms().canonicalJson()));
        events.termsRevised(contract, revisedBy, revisedAt);
        log.info("Contract {} terms revised by {}, signedContentHash {}", command.contractId(), command.actorId(),
                contract.getCoffeeTerms().signedContentHash());
        return CoffeeContractView.from(contract);
    }
}
