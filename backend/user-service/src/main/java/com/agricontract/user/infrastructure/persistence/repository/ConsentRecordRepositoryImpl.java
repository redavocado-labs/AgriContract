package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.ConsentRecord;
import com.agricontract.user.domain.model.vo.ConsentAction;
import com.agricontract.user.domain.model.vo.ConsentCode;
import com.agricontract.user.domain.repository.ConsentRecordRepository;
import com.agricontract.user.infrastructure.persistence.entity.ConsentRecordJpaEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ConsentRecordRepositoryImpl implements ConsentRecordRepository {

    private final ConsentRecordJpaRepository jpa;

    @Override
    public void append(ConsentRecord record) {
        ConsentRecordJpaEntity entity = new ConsentRecordJpaEntity();
        entity.setConsentRecordId(record.consentRecordId());
        entity.setCode(record.code().name());
        entity.setScopeType(record.code().scopeType().name());
        entity.setScopeId(record.scopeId());
        entity.setAction(record.action().name());
        entity.setStatementVersion(record.statementVersion());
        entity.setStatementHash(record.statementHash());
        entity.setActorUserId(record.actorUserId());
        entity.setOrganizationId(record.organizationId());
        entity.setRecordedAt(record.recordedAt());
        jpa.saveAndFlush(entity);
    }

    @Override
    public Optional<ConsentRecord> findByRecordId(String consentRecordId) {
        return jpa.findByConsentRecordId(consentRecordId).map(ConsentRecordRepositoryImpl::toDomain);
    }

    @Override
    public List<ConsentRecord> findCurrent(Visible v) {
        return toDomain(jpa.findCurrent(v.userId(), v.organizationId(), name(v), v.scopeId()));
    }

    @Override
    public List<ConsentRecord> findHistory(Visible v, int page, int size) {
        return toDomain(jpa.findHistory(v.userId(), v.organizationId(), name(v), v.scopeId(),
                PageRequest.of(page, size)));
    }

    @Override
    public long countHistory(Visible v) {
        return jpa.countHistory(v.userId(), v.organizationId(), name(v), v.scopeId());
    }

    @Override
    public List<ConsentRecord> findCurrentByScopeIds(Collection<String> scopeIds) {
        return scopeIds.isEmpty() ? List.of() : toDomain(jpa.findCurrentByScopeIds(scopeIds));
    }

    private static String name(Visible visible) {
        return visible.code() == null ? null : visible.code().name();
    }

    private static List<ConsentRecord> toDomain(List<ConsentRecordJpaEntity> rows) {
        return rows.stream().map(ConsentRecordRepositoryImpl::toDomain).toList();
    }

    private static ConsentRecord toDomain(ConsentRecordJpaEntity e) {
        return new ConsentRecord(e.getConsentRecordId(), ConsentCode.valueOf(e.getCode()), e.getScopeId(),
                ConsentAction.valueOf(e.getAction()), e.getStatementVersion(), e.getStatementHash(),
                e.getActorUserId(), e.getOrganizationId(), e.getRecordedAt());
    }
}
