package com.agricontract.user.application.dto;

import java.time.Instant;
import java.util.List;

// notification.organization_authority_notice_requested (notification-commands.yaml). recipientContact is an email,
// never a phone (D149). revokeLinkToken only on notices to the legal representative.
public record AuthorityNotice(String organizationId, String organizationName, String noticeType,
                             String recipientKind, String recipientContact, String memberName,
                             List<String> permissions, Instant expiresAt, String revokeLinkToken,
                             Instant occurredAt) {
}
