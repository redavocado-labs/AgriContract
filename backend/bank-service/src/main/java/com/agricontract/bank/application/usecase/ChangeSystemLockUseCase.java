package com.agricontract.bank.application.usecase;

import com.agricontract.bank.application.dto.VerifierLockRequest;
import com.agricontract.bank.application.dto.VerifierLockRequest.Action;
import com.agricontract.bank.application.exception.VerifierRequestException;
import com.agricontract.bank.application.port.SecurityEventPublisher;
import com.agricontract.bank.application.port.SystemLockStore;
import com.agricontract.bank.application.port.TransactionRunner;
import com.agricontract.bank.application.port.VerifierKeyLookup;
import com.agricontract.bank.application.security.VerifierSignature;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;

import static com.agricontract.bank.application.exception.VerifierRequestException.Code.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeSystemLockUseCase {
    private static final Duration TIMESTAMP_WINDOW = Duration.ofSeconds(300);

    private final VerifierKeyLookup keys;
    private final SystemLockStore locks;
    private final SecurityEventPublisher events;
    private final TransactionRunner transactions;
    private final Clock clock;

    public void execute(Action expectedAction, VerifierLockRequest request) {
        var key = keys.find(request.keyId())
                .orElseThrow(() -> new VerifierRequestException(EXTERNAL_KEY_UNKNOWN));
        if (!VerifierSignature.verifies(key.publicKey(), request.signedPayload(), request.signature())
                || request.action() != expectedAction) {
            throw new VerifierRequestException(EXTERNAL_SIGNATURE_INVALID);
        }

        var now = clock.instant();
        if (Duration.between(now, request.timestamp()).abs().compareTo(TIMESTAMP_WINDOW) > 0) {
            throw new VerifierRequestException(SIGNATURE_TIMESTAMP_OUT_OF_WINDOW);
        }

        transactions.inTransaction(() -> {
            locks.lockExclusively();
            if (!locks.recordNonce(request.nonce(), request.action(), now)) {
                throw new VerifierRequestException(NONCE_REPLAYED);
            }
            boolean active = locks.isActive();
            if (expectedAction == Action.LOCK) {
                if (active) {
                    throw new VerifierRequestException(SYSTEM_ALREADY_LOCKED);
                }
                locks.activate(request.reason(), key.orgId(), request.nonce(), now);
            } else {
                if (!active) {
                    throw new VerifierRequestException(SYSTEM_NOT_LOCKED);
                }
                locks.release(request.reason(), key.orgId(), request.nonce(), now);
            }
            events.lockChanged(request, key.orgId(), now);
        });
        log.info("event=system_lock_changed action={} keyId={}", expectedAction, request.keyId());
    }
}
