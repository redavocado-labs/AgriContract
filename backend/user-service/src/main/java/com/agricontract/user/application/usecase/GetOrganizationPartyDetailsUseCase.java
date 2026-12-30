package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.PartyDetailsResponse;

public interface GetOrganizationPartyDetailsUseCase {
    PartyDetailsResponse execute(String organizationId);
}
