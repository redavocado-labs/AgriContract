package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.RoleChange;

public interface RoleChangeRepository {

    // Newest first; targetUserId null for every user. page is zero-based.
    UserProfileRepository.PageSlice<RoleChange> search(String targetUserId, int page, int size);
}
