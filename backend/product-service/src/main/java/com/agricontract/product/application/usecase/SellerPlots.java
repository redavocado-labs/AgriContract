package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileContent;
import com.agricontract.product.application.port.PlotFileStore;
import com.agricontract.product.common.exception.NotPlotOwnerException;
import com.agricontract.product.common.exception.PlotFileNotFoundException;
import com.agricontract.product.common.exception.PlotFileNotReadyException;
import com.agricontract.product.common.exception.PlotNotFoundException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.PlotFile;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotFileRepository;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Shared by the plot reads of #901. The contract answers 404 for an unknown or deleted plot (D113) and 403 for a
 * plot of another seller (getMyPlot, listMyPlotFiles, downloadMyPlotFile), as uploadCadastralExtract does.
 */
@Component
@RequiredArgsConstructor
class SellerPlots {

    private final PlotRegistryRepository plotRegistryRepository;
    private final PlotFileRepository plotFileRepository;
    private final PlotFileStore plotFileStore;

    PlotRegistryEntry own(String sellerId, String registryEntryId) {
        PlotRegistryEntry plot = plotRegistryRepository.findAllById(List.of(new RegistryEntryId(registryEntryId)))
                .stream()
                .filter(p -> !p.isDeleted())
                .findFirst()
                .orElseThrow(() -> new PlotNotFoundException(registryEntryId));
        if (!plot.isOwnedBy(sellerId)) {
            throw new NotPlotOwnerException(registryEntryId);
        }
        return plot;
    }

    /** A READY file of this plot, opened; 404 when the file is not the plot's, 409 while scanning or rejected. */
    PlotFileContent openReady(RegistryEntryId plotId, String fileId) {
        PlotFile file = plotFileRepository.findById(fileId)
                .filter(f -> f.registryEntryId().equals(plotId))
                .orElseThrow(() -> new PlotFileNotFoundException(fileId));
        switch (file.status()) {
            case PENDING_SCAN -> throw PlotFileNotReadyException.scanning();
            case FAILED -> throw PlotFileNotReadyException.rejected();
            case READY -> {
            }
        }
        PlotFileStore.FileContent content = plotFileStore.open(file.fileId());
        return new PlotFileContent(fileName(file), content.contentType(), content.contentLength(), content.body());
    }

    // the raw upload carries no name: e.g. cadastral-extract-<fileId>.pdf
    static String fileName(PlotFile file) {
        String extension = switch (file.contentType()) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            default -> ".pdf";
        };
        return file.kind().name().toLowerCase().replace('_', '-') + "-" + file.fileId() + extension;
    }
}
