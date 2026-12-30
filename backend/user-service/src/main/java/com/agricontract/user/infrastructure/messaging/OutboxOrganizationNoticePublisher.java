package com.agricontract.user.infrastructure.messaging;

import com.agricontract.user.application.dto.OrganizationInvitationNotice;
import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.user.application.dto.AuthorityNotice;
import com.agricontract.user.application.port.OrganizationNoticePublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// notification.organization_authority_notice_requested (notification-commands.yaml, design §10.5), aggregate = the
// organization.
@Component
@RequiredArgsConstructor
public class OutboxOrganizationNoticePublisher implements OrganizationNoticePublisher {

    static final String PRODUCER = "user-service";
    static final String COMMAND_TYPE = "notification.organization_authority_notice_requested";
    static final String INVITATION_TYPE = "notification.organization_invitation_requested";

    private final OutboxWriter outbox;

    @Override
    public void authorityNotice(AuthorityNotice notice) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("organizationId", notice.organizationId());
        payload.put("organizationName", notice.organizationName());
        payload.put("noticeType", notice.noticeType());
        payload.put("recipientKind", notice.recipientKind());
        payload.put("recipientContact", notice.recipientContact());
        payload.put("memberName", notice.memberName());
        payload.put("permissions", notice.permissions());
        payload.put("expiresAt", notice.expiresAt() == null ? null : notice.expiresAt().toString());
        payload.put("contractId", null);
        payload.put("pendingSigningTasks", null);
        payload.put("revokeLinkToken", notice.revokeLinkToken());
        outbox.append(new EventEnvelope(UUID.randomUUID(), COMMAND_TYPE, 1, notice.occurredAt(), PRODUCER,
                notice.organizationId(), UUID.randomUUID().toString(), null, null, payload));
    }

    @Override
    public void invitation(OrganizationInvitationNotice notice) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("invitationId", notice.invitationId());
        payload.put("organizationName", notice.organizationName());
        payload.put("recipientEmail", notice.recipientEmail());
        payload.put("permissions", notice.permissions());
        payload.put("expiresAt", notice.expiresAt().toString());
        outbox.append(new EventEnvelope(UUID.randomUUID(), INVITATION_TYPE, 1, notice.occurredAt(), PRODUCER,
                notice.organizationId(), UUID.randomUUID().toString(), null, null, payload));
    }
}
