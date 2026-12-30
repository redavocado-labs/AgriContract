package com.agricontract.user.application.port;

import com.agricontract.user.application.dto.OrganizationInvitationNotice;
import com.agricontract.user.application.dto.AuthorityNotice;

// Writes the notice in the caller's transaction (outbox), so it is sent only if the change it reports commits.
public interface OrganizationNoticePublisher {
    void authorityNotice(AuthorityNotice notice);

    void invitation(OrganizationInvitationNotice notice);
}
