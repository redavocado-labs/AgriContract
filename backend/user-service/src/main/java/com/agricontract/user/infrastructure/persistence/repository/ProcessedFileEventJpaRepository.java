package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.infrastructure.persistence.entity.ProcessedFileEventJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ProcessedFileEventJpaRepository extends JpaRepository<ProcessedFileEventJpaEntity, String> {

    // Locking read on idx_processed_file_events_file: the latest committed rows, oldest first.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ProcessedFileEventJpaEntity e where e.fileId = :fileId order by e.processedAt, e.eventId")
    List<ProcessedFileEventJpaEntity> lockByFileId(@Param("fileId") String fileId, Pageable pageable);
}
