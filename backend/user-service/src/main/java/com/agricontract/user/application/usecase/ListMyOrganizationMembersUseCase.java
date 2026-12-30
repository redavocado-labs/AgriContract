package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationMemberResponse;

import java.util.List;

public interface ListMyOrganizationMembersUseCase {
    List<OrganizationMemberResponse> execute(String userId);
}
