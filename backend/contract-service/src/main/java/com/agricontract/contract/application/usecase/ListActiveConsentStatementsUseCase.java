package com.agricontract.contract.application.usecase;

import com.agricontract.contract.domain.model.consent.ConsentStatement;
import com.agricontract.contract.domain.model.consent.ConsentStatements;
import com.agricontract.contract.domain.model.consent.SignedContractConsentStatements;
import com.agricontract.contract.domain.model.consent.OperationalConsentStatements;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** listActiveActionConsentStatements (consent audit §2, #849): the sentences the client must show, word for word. */
@Service
@RequiredArgsConstructor
public class ListActiveConsentStatementsUseCase {
    private static final Set<String> READERS = Set.of("BUYER", "SELLER", "ARBITRATOR");
    private static final String ROLE_SEPARATOR = "_AS_";

    private final ConsentStatements signing;
    private final OperationalConsentStatements operational;
    private final SignedContractConsentStatements signedContract;

    public record ActiveStatement(String actionType, String role, ConsentStatement statement) {
        /** A statement code is always {action}_AS_{role}. */
        static ActiveStatement of(ConsentStatement statement) {
            String code = statement.statementCode();
            int at = code.lastIndexOf(ROLE_SEPARATOR);
            return new ActiveStatement(code.substring(0, at), code.substring(at + ROLE_SEPARATOR.length()), statement);
        }
    }

    /** By code; action null for all, and an action without a statement gives an empty list. */
    public List<ActiveStatement> execute(String action, Set<String> roles) {
        if (Collections.disjoint(roles, READERS)) {
            throw new UnauthorizedContractAccessException("This role gives no contract consent.");
        }
        return Stream.of(signing.active(), operational.active(), signedContract.active()).flatMap(List::stream)
                .map(ActiveStatement::of)
                .filter(s -> action == null || action.equals(s.actionType()))
                .sorted(Comparator.comparing(s -> s.statement().statementCode()))
                .toList();
    }
}
