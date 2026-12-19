package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.vo.KycDocumentStatus;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import com.agricontract.user.infrastructure.persistence.entity.KycDocumentJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface KycDocumentJpaRepository extends JpaRepository<KycDocumentJpaEntity, String> {

    Optional<KycDocumentJpaEntity> findByUserIdAndIdempotencyKey(String userId, String idempotencyKey);

    List<KycDocumentJpaEntity> findByUserIdAndDeletedAtIsNullOrderByUploadedAtDescDocumentIdDesc(String userId);

    Optional<KycDocumentJpaEntity> findByDocumentIdAndUserIdAndDeletedAtIsNull(String documentId, String userId);

    long countByUserIdAndDeletedAtIsNull(String userId);

    boolean existsByUserIdAndTypeAndStatusAndDeletedAtIsNull(String userId, KycDocumentType type,
                                                             KycDocumentStatus status);

    // SELECT ... FOR UPDATE on the primary key: the row, or the gap where it would be inserted.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from KycDocumentJpaEntity d where d.documentId = :documentId")
    Optional<KycDocumentJpaEntity> findByIdForUpdate(@Param("documentId") String documentId);
}
