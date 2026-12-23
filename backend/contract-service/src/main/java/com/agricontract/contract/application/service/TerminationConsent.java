package com.agricontract.contract.application.service;

import com.agricontract.contract.application.dto.IssuedOtp;
import com.agricontract.contract.application.dto.OtpEmail;
import com.agricontract.contract.application.dto.SignChallengeView;
import com.agricontract.contract.application.dto.TerminationCommands;
import com.agricontract.contract.application.dto.UserInfo;
import com.agricontract.contract.application.exception.IdempotencyKeyReusedException;
import com.agricontract.contract.application.exception.OtpEmailNotSentException;
import com.agricontract.contract.application.port.IdempotencyStore;
import com.agricontract.contract.application.port.OtpCodes;
import com.agricontract.contract.application.port.OtpEmailPort;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.port.UserPort;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.ConsentActionType;
import com.agricontract.contract.domain.model.consent.ConsentEvidence;
import com.agricontract.contract.domain.model.consent.SignedContractConsentStatements;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.signature.OtpChallenge;
import com.agricontract.contract.domain.model.signature.OtpPolicy;
import com.agricontract.contract.domain.repository.ConsentEvidenceRepository;
import com.agricontract.contract.domain.repository.OtpChallengeRepository;
import com.agricontract.contract.domain.repository.TerminationChallengeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The consent of a party who ends a contract (D137): the ticked statement, and for the two steps that really end it a
 * fresh login and an emailed code bound to the proposal or the fault decision it was asked for. The use case gives its
 * own rules as one function, run at initiate and again when the code comes back, so both check the same things.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TerminationConsent {
    private static final String CHALLENGE_NOT_ACTIVE = "OTP_CHALLENGE_NOT_ACTIVE";
    private static final String OTP_NOT_FOUND = "OTP_CHALLENGE_NOT_FOUND";
    private static final String OTP_FOR_OTHER_CONTRACT = "OTP_CONTRACT_MISMATCH";
    private static final String OTP_INVALID = "OTP_INVALID";

    private final SignerEligibility eligibility;
    private final UserPort users;
    private final IdempotencyStore keys;
    private final SignedContractConsentStatements statements;
    private final ConsentEvidenceRepository consents;
    private final OtpChallengeIssuer issuer;
    private final OtpChallengeRepository challenges;
    private final TerminationChallengeRepository bindings;
    private final OtpCodes otpCodes;
    private final OtpPolicy policy;
    private final OtpEmailPort otpEmailPort;
    private final TransactionRunner transactions;
    private final Clock clock;

    /** The contract under its row lock and the caller's side of it. */
    public record Party(Contract contract, SignerRole role) {
    }

    /**
     * An ending the rules allow right now.
     *
     * @param basisId the proposal or the fault decision the code is bound to
     * @param act     ends the contract; run only once the code matched
     */
    public record Ending(String basisId, Runnable act) {
    }

    /** One call: who, on which action, under which key. */
    public record Call(ConsentActionType action, String actorId, UUID idempotencyKey, String requestHash) {
    }

    /** Records the ticked statement in the caller's transaction; a version or fingerprint not in force is 409. */
    public ConsentEvidence record(Party party, ConsentActionType action, String actorId,
                                  TerminationCommands.Consent consent, UUID idempotencyKey) {
        transactions.requireTransaction();
        ConsentEvidence evidence = statements.consent(party.contract(), action, party.role(), actorId,
                consent.statementVersion(), consent.presentedContentHash(), UUID.randomUUID(), now(),
                idempotencyKey.toString());
        consents.append(evidence);
        return evidence;
    }

    /** Consent + code + email; nothing ends. A replay of the key returns the same code's id and sends no email. */
    public SignChallengeView initiate(Call call, TerminationCommands.Consent consent, Instant authTime,
                                      Supplier<Party> lock, Function<Party, Ending> rules) {
        eligibility.requireFreshLogin(authTime);
        UserInfo user = users.findUser(call.actorId()).orElseThrow(() ->
                new UnauthorizedContractAccessException("No profile was found for this account."));
        String operation = "INITIATE_" + call.action().name();
        IssuedOtp issued = transactions.inTransaction(() -> {
            Party party = lock.get();
            IdempotencyStore.Outcome outcome = keys.claim(call.actorId(), operation, call.idempotencyKey(),
                    call.requestHash());
            if (outcome == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (outcome == IdempotencyStore.Outcome.REPLAY) {
                return null;
            }
            Ending ending = rules.apply(party);
            IssuedOtp otp = issuer.issue(party.contract(),
                    record(party, call.action(), call.actorId(), consent, call.idempotencyKey()), authTime);
            bindings.insert(otp.challenge().otpId(), ending.basisId());
            keys.recordResult(call.actorId(), operation, call.idempotencyKey(), otp.challenge().otpId().toString());
            return otp;
        });
        return issued == null ? replayed(call, operation) : send(call, issued, user.email());
    }

    /**
     * Checks the code and ends the contract in one transaction. A wrong code is counted and committed before the
     * refusal, as in signing, and does not use up the Idempotency-Key. A repeated call is a no-op.
     */
    public void verify(Call call, TerminationCommands.Code code, Supplier<Party> lock, Function<Party, Ending> rules) {
        eligibility.requireFreshLogin(code.authTime());
        RuntimeException refusal = transactions.inTransaction(() -> verifyInTx(call, code, lock, rules));
        if (refusal != null) {
            throw refusal;
        }
    }

    private RuntimeException verifyInTx(Call call, TerminationCommands.Code code, Supplier<Party> lock,
                                        Function<Party, Ending> rules) {
        Party party = lock.get();
        String operation = call.action().name();
        var previous = keys.lookup(call.actorId(), operation, call.idempotencyKey(), call.requestHash());
        if (previous.isPresent()) {
            if (previous.get() == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            return null;
        }
        OtpChallenge challenge = challenges.findByIdForUpdate(code.otpId())
                .filter(c -> c.actionType() == call.action())
                .orElseThrow(() -> new ContractConflictException(OTP_NOT_FOUND, "No such code for this action."));
        if (!challenge.userId().equals(call.actorId()) || challenge.signerRole() != party.role()) {
            throw new UnauthorizedContractAccessException("This code belongs to another user.");
        }
        if (!challenge.contractId().equals(party.contract().getContractId().value())) {
            throw new ContractConflictException(OTP_FOR_OTHER_CONTRACT, "This code is for another contract.");
        }
        Instant now = now();
        challenge.ensureUsable(now, policy.maxAttempts());
        Ending ending = rules.apply(party);
        if (bindings.findBasisId(challenge.otpId()).filter(ending.basisId()::equals).isEmpty()) {
            throw new ContractConflictException(OTP_NOT_FOUND,
                    "This code was sent for another proposal or decision; request a new one.");
        }
        if (!otpCodes.matches(code.otpCode(), challenge.otpHash())) {
            int left = policy.maxAttempts() - challenges.recordFailedAttempt(challenge.otpId());
            return left > 0
                    ? new ContractConflictException(OTP_INVALID,
                            "Wrong code; " + left + " attempt" + (left == 1 ? "" : "s") + " left.")
                    : new ContractConflictException(OtpChallenge.OTP_LOCKED,
                            "Wrong code and no attempts left; request a new code.");
        }
        challenges.markVerified(challenge.otpId(), now);
        if (keys.claim(call.actorId(), operation, call.idempotencyKey(), call.requestHash())
                != IdempotencyStore.Outcome.FIRST) {
            throw new IllegalStateException("Idempotency-Key " + call.idempotencyKey() + " claimed concurrently");
        }
        ending.act().run();
        return null;
    }

    private SignChallengeView send(Call call, IssuedOtp issued, String email) {
        OtpChallenge challenge = issued.challenge();
        if (email == null || email.isBlank()) {
            issuer.expire(challenge.otpId());
            throw new UnauthorizedContractAccessException("Your profile has no email to send the code to.");
        }
        try {
            otpEmailPort.send(new OtpEmail(challenge.otpId().toString(), call.actorId(), email,
                    challenge.contractId(), issued.code(), challenge.signedContentHash(), challenge.expiresAt(),
                    call.action().name()));
        } catch (OtpEmailNotSentException notSent) {
            issuer.expire(challenge.otpId());
            throw notSent;
        }
        log.info("event=termination_code_sent contractId={} action={} party={} otpId={}", challenge.contractId(),
                call.action(), challenge.signerRole(), challenge.otpId());
        return new SignChallengeView(challenge.otpId(), challenge.expiresAt());
    }

    private SignChallengeView replayed(Call call, String operation) {
        OtpChallenge challenge = keys.resultOf(call.actorId(), operation, call.idempotencyKey())
                .map(UUID::fromString)
                .flatMap(challenges::findById)
                .orElseThrow(() -> new IllegalStateException("Idempotency record without challenge"));
        if (!challenge.isUsable(clock.instant(), policy.maxAttempts())) {
            throw new ContractConflictException(CHALLENGE_NOT_ACTIVE,
                    "The code for this request is no longer valid; request a new one with a new Idempotency-Key.");
        }
        return new SignChallengeView(challenge.otpId(), challenge.expiresAt());
    }

    /** Microsecond precision, as MySQL TIMESTAMP(6) stores. */
    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
