package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotWriteKeyRepository;
import com.agricontract.product.infrastructure.persistence.entity.PlotWriteKeyJpaEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class PlotWriteKeyRepositoryImpl implements PlotWriteKeyRepository {

    private final PlotWriteKeyJpaRepository jpaRepository;

    @Override
    public Optional<StoredWrite> find(String sellerId, String idempotencyKey) {
        return jpaRepository.findBySellerIdAndIdempotencyKey(sellerId, idempotencyKey)
                .map(row -> new StoredWrite(row.getOperation(),
                        row.getRegistryEntryId() == null ? null : new RegistryEntryId(row.getRegistryEntryId()),
                        row.getRequestFingerprint(), row.getResponseStatus(), row.getResponseBody()));
    }

    @Override
    public void record(String sellerId, String idempotencyKey, StoredWrite write, Instant now) {
        try {
            jpaRepository.saveAndFlush(PlotWriteKeyJpaEntity.builder()
                    .sellerId(sellerId)
                    .idempotencyKey(idempotencyKey)
                    .operation(write.operation())
                    .registryEntryId(write.target() == null ? null : write.target().value())
                    .requestFingerprint(write.requestFingerprint())
                    .responseStatus(write.responseStatus())
                    .responseBody(write.responseBody())
                    .createdAt(LocalDateTime.ofInstant(now, ZoneOffset.UTC))
                    .build());
        } catch (DataIntegrityViolationException e) {
            throw new WriteConflictException("Idempotency-Key " + idempotencyKey + " was already used", e);
        }
    }
}
