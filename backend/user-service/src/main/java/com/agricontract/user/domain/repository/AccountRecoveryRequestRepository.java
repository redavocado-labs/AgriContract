package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.AccountRecoveryRequest;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AccountRecoveryRequestRepository {

    // Caller's transaction, like every write here.
    void insert(AccountRecoveryRequest request);

    // A second request of the same account that would be WAITING or OBJECTED raises RECOVERY_ALREADY_PENDING.
    void update(AccountRecoveryRequest request);

    // Append-only: who decided what and why, one row per decision.
    void recordDecision(String requestId, String operatorId, boolean approve, String reason, Instant at);

    // SELECT ... FOR UPDATE. Caller's transaction.
    Optional<AccountRecoveryRequest> lockById(String requestId);

    // Oldest first; status null for every status. page is zero-based.
    UserProfileRepository.PageSlice<AccountRecoveryRequest> page(AccountRecoveryStatus status, int page, int size);

    List<String> findDue(Instant now, int limit);

    // True while a request of this account is WAITING or OBJECTED: the account cannot sign.
    boolean isPending(String userId);
}
