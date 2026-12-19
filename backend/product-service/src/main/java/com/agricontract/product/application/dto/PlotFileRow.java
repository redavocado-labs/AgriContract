package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.PlotFile;
import com.agricontract.product.domain.model.vo.PlotFileKind;

import java.time.Instant;

/** PlotFileRow (supplementary-services-api.yaml): one cadastral extract or field photo of a plot (#901). */
public record PlotFileRow(String fileId, PlotFileKind kind, String contentType, String status, Instant uploadedAt) {

    public static PlotFileRow from(PlotFile file) {
        String status = switch (file.status()) {
            case PENDING_SCAN -> "PROCESSING";
            case READY -> "READY";
            case FAILED -> "FAILED";
        };
        return new PlotFileRow(file.fileId(), file.kind(), file.contentType(), status, file.uploadedAt());
    }
}
