package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.ContractReadViews.TermsRevisionView;
import com.agricontract.contract.application.port.TermsComparison;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.ContractReadAccess;
import com.agricontract.contract.domain.repository.TermsRevisionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

/** listContractTermsRevisions (#1052): who changed which term, newest first. For the two parties only. */
@Service
@RequiredArgsConstructor
public class ListTermsRevisionsUseCase {
    private final ContractReadAccess access;
    private final TermsRevisionRepository revisions;
    private final TermsComparison comparison;
    private final TransactionRunner transactions;

    public List<TermsRevisionView> execute(String contractId, String actorId, Set<String> roles) {
        return transactions.inTransaction(() -> {
            access.require(contractId, actorId, roles, Set.of());
            return revisions.findByContractId(contractId).stream().map(r -> new TermsRevisionView(r.revisedAt(),
                    r.revisedBy(), comparison.changes(r.previousTerms(), r.revisedTerms()))).toList();
        });
    }
}
