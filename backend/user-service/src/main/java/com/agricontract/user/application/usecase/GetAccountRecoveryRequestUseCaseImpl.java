package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRecoveryDetailResponse;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.RecoveryDocumentScans;
import com.agricontract.user.domain.exception.AccountRecoveryNotFoundException;
import com.agricontract.user.domain.model.AccountRecoveryRequest;
import com.agricontract.user.domain.model.ReadAuditEntry;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
import com.agricontract.user.domain.model.vo.RecoveryDocumentType;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.AccountRecoveryRequestRepository;
import com.agricontract.user.domain.repository.ReadAuditRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.Arrays;
import java.util.List;

/**
 * getAccountRecoveryRequest (design §14): what an OPERATOR needs to decide, with the old phone to call (D171). Audited
 * before anything is returned, fail-closed like the KYC reads: no audit row, no data (503 READ_AUDIT_UNAVAILABLE).
 */
@Service
@RequiredArgsConstructor
public class GetAccountRecoveryRequestUseCaseImpl implements GetAccountRecoveryRequestUseCase {

    private final AccountRecoveryRequestRepository requests;
    private final UserProfileRepository users;
    private final RecoveryDocumentScans scans;
    private final ReadAuditRepository readAudit;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public AccountRecoveryDetailResponse execute(String actorId, String actorRole, String requestId) {
        AccountRecoveryRequest request = requests.findById(requestId)
                .orElseThrow(() -> new AccountRecoveryNotFoundException(requestId));
        readAudit.append(ReadAuditEntry.accountRecoveryRead(actorId, actorRole, requestId,
                OrganizationClock.now(clock)));
        AccountRecoveryRequest.Submission form = request.getSubmission();
        return new AccountRecoveryDetailResponse(requestId, request.getUserId(), request.getStatus(),
                request.getSubmittedAt(), request.getWaitUntil(), form.accountEmailOrPhone(), form.fullName(),
                form.idNumber(), oldPhone(request), form.newEmail(), form.newPhone(), documents(form),
                requests.findDecisions(requestId).stream().map(d -> new AccountRecoveryDetailResponse.Decision(
                        d.approve() ? "APPROVE" : "REJECT", d.reason(), d.operatorId(), d.at())).toList(),
                request.getSystemCloseReason());
    }

    // Once decided or closed, the phone kept then: the account may have a new one by now.
    private String oldPhone(AccountRecoveryRequest request) {
        if (request.getStatus() != AccountRecoveryStatus.SUBMITTED) {
            return request.getOldPhone();
        }
        return request.getUserId() == null ? null
                : users.findById(new UserId(request.getUserId())).map(UserProfile::getVerifiedPhone).orElse(null);
    }

    private List<AccountRecoveryDetailResponse.Document> documents(AccountRecoveryRequest.Submission form) {
        return transactions.inTransaction(() -> Arrays.stream(RecoveryDocumentType.values())
                .flatMap(type -> form.fileId(type).stream().map(fileId -> new AccountRecoveryDetailResponse.Document(
                        type, scans.of(fileId).name())))
                .toList());
    }
}
