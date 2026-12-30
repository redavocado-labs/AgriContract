package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.domain.model.RoleChange;
import com.agricontract.user.domain.repository.RoleChangeRepository;
import com.agricontract.user.infrastructure.persistence.entity.RoleChangeJpaEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class RoleChangeRepositoryImpl implements RoleChangeRepository {

    private final RoleChangeJpaRepository jpaRepository;

    @Override
    public UserProfileRepository.PageSlice<RoleChange> search(String targetUserId, int page, int size) {
        Page<RoleChangeJpaEntity> found = jpaRepository.search(targetUserId,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "changedAt", "id")));
        return new UserProfileRepository.PageSlice<>(found.getContent().stream().map(r -> new RoleChange(r.getChangedAt(), r.getActorId(),
                r.getTargetUserId(), r.getOldRole(), r.getNewRole(), r.getOutcome())).toList(),
                found.getTotalElements());
    }
}
