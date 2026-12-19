package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.PlotFile;
import com.agricontract.product.domain.model.vo.PlotFileKind;
import com.agricontract.product.domain.model.vo.RegistryEntryId;

import java.util.List;
import java.util.Optional;

/** The files sellers sent for their plots, every one kept (UC10 history). */
public interface PlotFileRepository {

    Optional<PlotFile> findById(String fileId);

    /**
     * Same as findById, holding a write lock until the transaction ends on the row, or on the gap where it would be,
     * so an insert of that file waits for the caller.
     */
    Optional<PlotFile> lockById(String fileId);

    /** The file a seller stored with this Idempotency-Key, if any: a repeat returns it instead of a second file. */
    Optional<PlotFile> findByUploaderAndKey(String uploadedBy, String idempotencyKey, PlotFileKind kind);

    /** The plot's most recent upload of this kind. */
    Optional<PlotFile> latestOf(RegistryEntryId registryEntryId, PlotFileKind kind);

    /** Every file of the plot, every kind and scan result, newest upload first (#901). */
    List<PlotFile> findByPlotNewestFirst(RegistryEntryId registryEntryId);

    /** Insert only; the same file or the same (uploader, key, kind) twice is WriteConflictException. */
    void insert(PlotFile file);

    void update(PlotFile file);
}
