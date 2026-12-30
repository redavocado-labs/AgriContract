package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ConsentStateResponse;
import com.agricontract.user.application.dto.SetConsentCommand;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.ConsentChangePublisher;
import com.agricontract.user.application.port.ConsentScopeOwners;
import com.agricontract.user.application.port.ConsentStatements;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.OrganizationMemberActions;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.ConsentConflictException;
import com.agricontract.user.domain.exception.ConsentScopeNotOwnedException;
import com.agricontract.user.domain.exception.OrganizationPermissionDeniedException;
import com.agricontract.user.domain.model.ConsentRecord;
import com.agricontract.user.domain.model.ConsentStatement;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.vo.ConsentAction;
import com.agricontract.user.domain.model.vo.ConsentCode;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.repository.ConsentRecordRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * setConsent (design §12, #851): appends one grant or withdrawal and its consent.changed event. The caller must have
 * seen the wording in force: its version and the hash of the text are compared with the server's own.
 * <p>
 * An RFQ, listing or contract consent belongs to the organization that owns it. The owning service is asked, never the
 * client, and before the transaction, so no row stays locked during the call; TRADE is checked again under the lock.
 */
@Service
@RequiredArgsConstructor
public class SetConsentUseCaseImpl implements SetConsentUseCase {

    static final String OPERATION = "SET_CONSENT";

    private final ConsentRecordRepository consents;
    private final ConsentStatements statements;
    private final ConsentScopeOwners scopeOwners;
    private final ConsentChangePublisher publisher;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationMemberActions actions;
    private final IdempotencyStore idempotency;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public ConsentStateResponse execute(SetConsentCommand command) {
        ConsentCode code = command.code();
        String scopeId = code.requireScope(command.scopeType(), command.scopeId());
        String fingerprint = RequestFingerprint.of(code.name(), scopeId, Boolean.toString(command.granted()),
                command.statementVersion(), command.presentedStatementHash());

        // a repeat answers what it recorded, even if the wording or the owner changed since
        Optional<String> recorded = transactions.inTransaction(() -> replayOf(command, fingerprint));
        if (recorded.isPresent()) {
            return state(recorded.get());
        }

        if (code == ConsentCode.TERMS_OF_USE && !command.granted()) {
            throw new ConsentConflictException(ConsentConflictException.NOT_WITHDRAWABLE,
                    "The terms of use cannot be withdrawn while the account is in use");
        }
        ConsentStatement statement = requireInForce(command);

        if (!code.belongsToOrganization()) {
            return state(actions.once(command.userId(), OPERATION, command.idempotencyKey(), fingerprint,
                    () -> append(command, scopeId, statement, null, OrganizationClock.now(clock))));
        }
        transactions.inForgottenRead(() -> {
            requireTrade(memberships.findByUser(command.userId()).orElse(null), Instant.now(clock));
            return null;
        });
        String owner = scopeOwners.ownerOrganizationId(code.scopeType(), scopeId);
        return state(actions.run(command.userId(), OPERATION, command.idempotencyKey(), fingerprint, acting -> {
            requireTrade(acting.caller(), acting.now());
            if (!acting.organization().getOrganizationId().equals(owner)) {
                throw new ConsentScopeNotOwnedException();
            }
            return append(command, scopeId, statement, owner, acting.now());
        }));
    }

    private Optional<String> replayOf(SetConsentCommand command, String fingerprint) {
        return idempotency.lookup(command.userId(), OPERATION, command.idempotencyKey(), fingerprint).map(outcome -> {
            if (outcome == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            return idempotency.resultOf(command.userId(), OPERATION, command.idempotencyKey()).orElseThrow();
        });
    }

    private ConsentStatement requireInForce(SetConsentCommand command) {
        ConsentStatement active = statements.active(command.code());
        if (!active.statementVersion().equals(command.statementVersion())) {
            throw new ConsentConflictException(ConsentConflictException.STATEMENT_OUTDATED,
                    "The wording in force is version " + active.statementVersion());
        }
        if (!active.statementHash().equals(command.presentedStatementHash())) {
            throw new ConsentConflictException(ConsentConflictException.CONTENT_MISMATCH,
                    "The wording shown is not the wording in force");
        }
        return active;
    }

    private static void requireTrade(OrganizationMembership member, Instant now) {
        if (member == null || !member.permissionsInEffect(now).contains(OrganizationPermission.TRADE)) {
            throw new OrganizationPermissionDeniedException("This needs TRADE in the organization");
        }
    }

    private String append(SetConsentCommand command, String scopeId, ConsentStatement statement,
                          String organizationId, Instant now) {
        ConsentRecord record = new ConsentRecord(UUID.randomUUID().toString(), command.code(), scopeId,
                command.granted() ? ConsentAction.GRANTED : ConsentAction.WITHDRAWN, statement.statementVersion(),
                statement.statementHash(), command.userId(), organizationId, now);
        consents.append(record);
        publisher.changed(record);
        return record.consentRecordId();
    }

    private ConsentStateResponse state(String consentRecordId) {
        return ConsentStateResponse.from(consents.findByRecordId(consentRecordId).orElseThrow());
    }
}
