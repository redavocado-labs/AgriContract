package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.model.vo.PlotFileKind;
import com.agricontract.product.infrastructure.persistence.entity.PlotFileJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PlotFileJpaRepository extends JpaRepository<PlotFileJpaEntity, String> {

    // a locking read of a missing row locks the gap on the primary key, so an insert of that file_id waits
    @Query(value = "SELECT file_id FROM plot_file WHERE file_id = :fileId FOR UPDATE", nativeQuery = true)
    List<String> lockById(@Param("fileId") String fileId);

    Optional<PlotFileJpaEntity> findByUploadedByAndIdempotencyKeyAndKind(String uploadedBy, String idempotencyKey,
                                                                          PlotFileKind kind);

    Optional<PlotFileJpaEntity> findFirstByRegistryEntryIdAndKindOrderByUploadedAtDescFileIdDesc(
            String registryEntryId, PlotFileKind kind);

    List<PlotFileJpaEntity> findByRegistryEntryIdOrderByUploadedAtDescFileIdDesc(String registryEntryId);
}
