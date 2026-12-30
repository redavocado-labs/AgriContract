package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationInvitationResponse;

import java.util.List;

public interface ListOrganizationInvitationsUseCase {
    // listMyOrganizationInvitations: sent by the caller's organization
    List<OrganizationInvitationResponse> sent(String userId);

    // listReceivedOrganizationInvitations: sent to the caller's verified email
    List<OrganizationInvitationResponse> received(String userId);
}
