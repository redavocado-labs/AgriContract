package com.agricontract.contract.application.usecase;

import com.agricontract.contract.domain.model.history.ContractMoment;
import com.agricontract.contract.domain.repository.ContractMomentRepository;
import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.OtpChallengeRepository;
import com.agricontract.contract.domain.repository.ReplacementProposalRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * D128: a replacement proposal lapses 3 business days after it was made. Its draft, still unsigned by one party, is
 * withdrawn by the system (contract.withdrawn gives the listing quantity back, contract.terminated WITHDRAW_OFFER with
 * requestedBy SYSTEM) and the proposal is closed; the old contract stays ACTIVE, untouched. One draft per transaction,
 * under the draft's row lock, the lock a signature takes: a second signature and the lapse never both succeed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExpireReplacementDraftsUseCase {
    private static final int BATCH = 100;

    private final ReplacementProposalRepository proposals;
    private final ContractRepository contracts;
    private final OtpChallengeRepository challenges;
    private final ContractEventPublisher events;
    private final ContractMomentRepository moments;
    private final TransactionRunner transactions;
    private final Clock clock;

    public int execute() {
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        List<String> drafts = proposals.findExpiredDraftIds(now, BATCH);
        int handled = 0;
        for (String draftId : drafts) {
            try {
                transactions.inTransaction(() -> expireOne(draftId, now));
                handled++;
            } catch (RuntimeException e) {
                log.error("event=replacement_draft_expiry_failed draftId={} reason={}", draftId, e.getMessage(), e);
            }
        }
        return handled;
    }

    private void expireOne(String draftId, Instant now) {
        Contract draft = contracts.findByIdForUpdate(new ContractId(draftId))
                .orElseThrow(() -> new IllegalStateException("Replacement draft " + draftId + " is missing"));
        if (draft.getStatus() == ContractStatus.OFFERED || draft.getStatus() == ContractStatus.NEGOTIATING) {
            draft.expireReplacementDraft();
            contracts.save(draft);
            challenges.expireAllUsable(draftId, now);
            moments.append(ContractMoment.ended(draftId, ContractMoment.Type.WITHDRAWN, null, now));
            events.contractWithdrawn(draft, now);
            events.offerWithdrawnTerminated(draft, null, now);
            log.info("event=replacement_draft_lapsed draftId={} replaces={}", draftId, draft.getReplacesContractId());
        }
        proposals.close(draftId, now);
    }
}
