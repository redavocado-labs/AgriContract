package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.vo.PlotFile;
import com.agricontract.product.domain.model.vo.PlotFileKind;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotFileRepository;
import com.agricontract.product.infrastructure.persistence.entity.PlotFileJpaEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class PlotFileRepositoryImpl implements PlotFileRepository {

    private final PlotFileJpaRepository jpaRepository;

    @Override
    public Optional<PlotFile> findById(String fileId) {
        return jpaRepository.findById(fileId).map(PlotFileRepositoryImpl::toDomain);
    }

    @Override
    @Transactional
    public Optional<PlotFile> lockById(String fileId) {
        if (jpaRepository.lockById(fileId).isEmpty()) {
            return Optional.empty();
        }
        return jpaRepository.findById(fileId).map(PlotFileRepositoryImpl::toDomain);
    }

    @Override
    public Optional<PlotFile> findByUploaderAndKey(String uploadedBy, String idempotencyKey, PlotFileKind kind) {
        return jpaRepository.findByUploadedByAndIdempotencyKeyAndKind(uploadedBy, idempotencyKey, kind)
                .map(PlotFileRepositoryImpl::toDomain);
    }

    @Override
    public Optional<PlotFile> latestOf(RegistryEntryId registryEntryId, PlotFileKind kind) {
        return jpaRepository.findFirstByRegistryEntryIdAndKindOrderByUploadedAtDescFileIdDesc(registryEntryId.value(),
                kind).map(PlotFileRepositoryImpl::toDomain);
    }

    @Override
    public List<PlotFile> findByPlotNewestFirst(RegistryEntryId registryEntryId) {
        return jpaRepository.findByRegistryEntryIdOrderByUploadedAtDescFileIdDesc(registryEntryId.value()).stream()
                .map(PlotFileRepositoryImpl::toDomain).toList();
    }

    @Override
    @Transactional
    public void insert(PlotFile file) {
        if (jpaRepository.existsById(file.fileId())) {
            throw new WriteConflictException("Plot file " + file.fileId() + " is already recorded", null);
        }
        try {
            jpaRepository.saveAndFlush(toEntity(file));
        } catch (DataIntegrityViolationException e) {
            throw new WriteConflictException("Plot file " + file.fileId() + " is already recorded", e);
        }
    }

    @Override
    @Transactional
    public void update(PlotFile file) {
        jpaRepository.saveAndFlush(toEntity(file));
    }

    private static PlotFileJpaEntity toEntity(PlotFile file) {
        return PlotFileJpaEntity.builder()
                .fileId(file.fileId())
                .registryEntryId(file.registryEntryId().value())
                .kind(file.kind())
                .status(file.status())
                .uploadedBy(file.uploadedBy())
                .idempotencyKey(file.idempotencyKey())
                .contentType(file.contentType())
                .fileSize(file.fileSize())
                .uploadedAt(utc(file.uploadedAt()))
                .scannedAt(utc(file.scannedAt()))
                .failureReason(file.failureReason())
                .build();
    }

    private static PlotFile toDomain(PlotFileJpaEntity e) {
        return new PlotFile(e.getFileId(), new RegistryEntryId(e.getRegistryEntryId()), e.getKind(), e.getStatus(),
                e.getUploadedBy(), e.getIdempotencyKey(), e.getContentType(), e.getFileSize(),
                e.getUploadedAt().toInstant(ZoneOffset.UTC),
                e.getScannedAt() == null ? null : e.getScannedAt().toInstant(ZoneOffset.UTC), e.getFailureReason());
    }

    private static LocalDateTime utc(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
