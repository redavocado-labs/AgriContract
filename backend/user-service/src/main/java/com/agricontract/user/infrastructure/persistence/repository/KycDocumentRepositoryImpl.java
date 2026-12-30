package com.agricontract.user.infrastructure.persistence.repository;

import java.util.stream.Collectors;
import java.util.Map;
import java.util.Collection;
import com.agricontract.user.domain.exception.DuplicateKycDocumentException;
import com.agricontract.user.domain.model.KycDocument;
import com.agricontract.user.domain.model.vo.KycDocumentStatus;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.infrastructure.persistence.entity.KycDocumentJpaEntity;
import com.agricontract.user.infrastructure.persistence.mapper.KycDocumentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class KycDocumentRepositoryImpl implements KycDocumentRepository {

    private final KycDocumentJpaRepository jpaRepository;
    private final KycDocumentMapper mapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(KycDocument document) {
        if (jpaRepository.existsById(document.getDocumentId())) {
            throw new DuplicateKycDocumentException(document.getDocumentId());
        }
        try {
            // persist, never merge: an existing row must be a duplicate, not overwritten
            jpaRepository.saveAndFlush(mapper.toJpaEntity(document));
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateKycDocumentException(document.getDocumentId());
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void update(KycDocument document) {
        KycDocumentJpaEntity entity = jpaRepository.findById(document.getDocumentId()).orElseThrow();
        entity.setStatus(document.getStatus());
        entity.setScannedAt(document.getScannedAt());
        entity.setFailureReason(document.getFailureReason());
        entity.setDeletedAt(document.getDeletedAt());
        jpaRepository.saveAndFlush(entity);
    }

    @Override
    public Optional<KycDocument> findByUserAndKey(String userId, String idempotencyKey) {
        return jpaRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).map(mapper::toDomain);
    }

    @Override
    public List<KycDocument> findActiveByUser(String userId) {
        return jpaRepository.findByUserIdAndDeletedAtIsNullOrderByUploadedAtDescDocumentIdDesc(userId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Optional<KycDocument> findActive(String userId, String documentId) {
        return jpaRepository.findByDocumentIdAndUserIdAndDeletedAtIsNull(documentId, userId).map(mapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<KycDocument> lockById(String documentId) {
        return jpaRepository.findByIdForUpdate(documentId).map(mapper::toDomain);
    }

    @Override
    public long countActive(String userId) {
        return jpaRepository.countByUserIdAndDeletedAtIsNull(userId);
    }

    @Override
    public Map<String, Long> countActiveByUsers(Collection<String> userIds) {
        return userIds.isEmpty() ? Map.of() : jpaRepository.countActiveByUsers(userIds).stream().collect(
                Collectors.toMap(KycDocumentJpaRepository.UserCount::getUserId,
                        KycDocumentJpaRepository.UserCount::getTotal));
    }

    @Override
    public boolean existsReadyActive(String userId, KycDocumentType type) {
        return jpaRepository.existsByUserIdAndTypeAndStatusAndDeletedAtIsNull(userId, type, KycDocumentStatus.READY);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteAllByUser(String userId) {
        jpaRepository.deleteAllByUserId(userId);
    }
}
