package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.repository.UserProfileRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Page;
import java.time.Instant;
import com.agricontract.user.infrastructure.persistence.entity.ReadAuditJpaEntity;
import com.agricontract.user.domain.exception.ReadAuditUnavailableException;
import com.agricontract.user.domain.model.ReadAuditEntry;
import com.agricontract.user.domain.repository.ReadAuditRepository;
import com.agricontract.user.infrastructure.persistence.mapper.ReadAuditMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ReadAuditRepositoryImpl implements ReadAuditRepository {

    private final ReadAuditJpaRepository jpaRepository;
    private final ReadAuditMapper mapper;

    @Override
    public void append(ReadAuditEntry entry) {
        try {
            // Flush now: a failed insert must surface before the caller returns the data, not at commit.
            jpaRepository.saveAndFlush(mapper.toJpaEntity(entry));
        } catch (DataAccessException e) {
            throw new ReadAuditUnavailableException(entry.resourceId(), e);
        }
    }

    @Override
    public UserProfileRepository.PageSlice<ReadAuditEntry> search(String actorId, Instant from, Instant to, int page, int size) {
        Page<ReadAuditJpaEntity> found = jpaRepository.search(actorId, from, to,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "accessedAt", "id")));
        return new UserProfileRepository.PageSlice<>(found.getContent().stream().map(e -> new ReadAuditEntry(e.getActorId(),
                e.getActorRole(), e.getResourceType(), e.getResourceId(), e.getCaseContext(), e.getAccessedAt()))
                .toList(), found.getTotalElements());
    }
}
