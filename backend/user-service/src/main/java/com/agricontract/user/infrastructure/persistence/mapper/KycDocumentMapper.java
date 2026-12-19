package com.agricontract.user.infrastructure.persistence.mapper;

import com.agricontract.user.domain.model.KycDocument;
import com.agricontract.user.infrastructure.persistence.entity.KycDocumentJpaEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface KycDocumentMapper {

    KycDocumentJpaEntity toJpaEntity(KycDocument domain);

    default KycDocument toDomain(KycDocumentJpaEntity entity) {
        return KycDocument.reconstitute(entity.getDocumentId(), entity.getUserId(), entity.getType(),
                entity.getContentType(), entity.getSizeBytes(), entity.getIdempotencyKey(), entity.getUploadedAt(),
                entity.getStatus(), entity.getScannedAt(), entity.getFailureReason(), entity.getDeletedAt());
    }
}
