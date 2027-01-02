package com.agricontract.user.application.service;

import com.agricontract.user.application.dto.AccountRecoveryNotice;
import com.agricontract.user.application.port.AccountRecoveryNoticePublisher;
import com.agricontract.user.domain.model.AccountRecoveryRequest;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.AccountRecoveryStage;
import com.agricontract.user.domain.model.vo.MembershipStatus;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Recovery notices (design §14) to the account's old email and the other active members of its organization, written in
 * the caller's transaction. Only proven addresses are mailed.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AccountRecoveryNotices {

    private final OrganizationMembershipRepository memberships;
    private final UserProfileRepository users;
    private final AccountRecoveryNoticePublisher publisher;

    /** oldEmail: the account's proven email before any change, or null. */
    public void send(UserProfile account, String oldEmail, String requestId, AccountRecoveryStage stage,
                     Instant waitUntil, String objectionLinkToken, Instant now) {
        String userId = account.getUserId().value();
        List<AccountRecoveryNotice.Recipient> recipients = new ArrayList<>();
        if (oldEmail != null) {
            recipients.add(new AccountRecoveryNotice.Recipient(userId, oldEmail, account.getRole().name()));
        }
        otherMembers(userId).stream()
                .filter(member -> member.verifiedContactEmail() != null)
                .forEach(member -> recipients.add(new AccountRecoveryNotice.Recipient(member.getUserId().value(),
                        member.verifiedContactEmail(), member.getRole().name())));
        if (recipients.isEmpty()) {
            // The contract needs at least one recipient.
            log.warn("event=account_recovery_notice_skipped userId={} stage={} reason=no_verified_email", userId,
                    stage);
            return;
        }
        publisher.publish(new AccountRecoveryNotice(userId, requestId, stage, waitUntil, objectionLinkToken,
                recipients, now));
    }

    /**
     * How a papers request ended, to the new email confirmed before it was sent (D184). The same for a request that
     * matched no account; not for one that a recovery by phone closed.
     */
    public void sendResult(AccountRecoveryRequest request, Instant now) {
        publisher.publishResult(request.getRequestId(), request.getSubmission().newEmail(), request.getStatus(), now);
    }

    private List<UserProfile> otherMembers(String userId) {
        List<String> others = memberships.organizationIdOf(userId).map(memberships::findByOrganization)
                .orElse(List.of()).stream()
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE && !m.getUserId().equals(userId))
                .map(OrganizationMembership::getUserId)
                .toList();
        return users.findAllById(others);
    }
}
