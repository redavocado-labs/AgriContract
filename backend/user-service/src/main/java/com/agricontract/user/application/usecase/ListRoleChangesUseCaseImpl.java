package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.dto.RoleChangeRow;
import com.agricontract.user.domain.model.RoleChange;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.repository.RoleChangeRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.stream.Collectors;

// listRoleChanges (ADMIN): the role change log, newest first.
@Service
@RequiredArgsConstructor
public class ListRoleChangesUseCaseImpl implements ListRoleChangesUseCase {

    private final RoleChangeRepository roleChanges;
    private final UserProfileRepository users;

    @Override
    public PageResult<RoleChangeRow> execute(String targetUserId, int page, int size) {
        UserProfileRepository.PageSlice<RoleChange> found = roleChanges.search(targetUserId, page, size);
        Map<String, String> names = users.findAllById(found.content().stream().map(RoleChange::targetUserId)
                .collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(p -> p.getUserId().value(), UserProfile::getOrganizationName));
        return new PageResult<>(found.content().stream().map(r -> new RoleChangeRow(r.changedAt(), r.actorId(),
                r.targetUserId(), names.get(r.targetUserId()), r.oldRole(), r.newRole(), r.outcome())).toList(),
                page, size, found.totalElements());
    }
}
