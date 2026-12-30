package com.agricontract.user.application.dto;

import java.time.Instant;
import java.util.List;

// notification.organization_invitation_requested
public record OrganizationInvitationNotice(String invitationId, String organizationId, String organizationName,
                                           String recipientEmail, List<String> permissions, Instant expiresAt,
                                           Instant occurredAt) {
}
