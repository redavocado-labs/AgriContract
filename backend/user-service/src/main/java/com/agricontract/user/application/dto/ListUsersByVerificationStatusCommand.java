package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.VerificationStatus;

// status null means the review queue, i.e. PENDING. q: part of the organization name; q and role null = no filter.
// Oldest submission first unless newestFirst. page is zero-based.
public record ListUsersByVerificationStatusCommand(
        VerificationStatus status,
        String q,
        Role role,
        boolean newestFirst,
        int page,
        int size
) {
}
