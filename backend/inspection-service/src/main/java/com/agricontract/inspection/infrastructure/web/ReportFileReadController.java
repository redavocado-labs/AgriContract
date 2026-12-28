package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.readmodel.ReportFileDownload;
import com.agricontract.inspection.application.usecase.ReadInspectionReportFile;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ReportFileReadController {
    private final ReadInspectionReportFile files;

    @GetMapping("/api/v1/inspections/{contractId}/milestones/{milestoneId}/report-files/{fileId}")
    public ResponseEntity<byte[]> read(@PathVariable String contractId, @PathVariable String milestoneId,
                                       @PathVariable String fileId) {
        return response(files.read(contractId, milestoneId, fileId));
    }

    @GetMapping("/api/v1/admin/inspections/level2/reports/{reportId}/file")
    public ResponseEntity<byte[]> download(@PathVariable String reportId) {
        return response(files.downloadLevel2(reportId));
    }

    private static ResponseEntity<byte[]> response(ReportFileDownload file) {
        String extension = switch (file.contentType()) {
            case "image/jpeg" -> "jpg";
            case "image/png" -> "png";
            case "application/pdf" -> "pdf";
            default -> throw new IllegalStateException("Unsupported report content type");
        };
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_TYPE, file.contentType())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename("inspection-report-" + file.fileId() + "." + extension).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .header("X-Content-Type-Options", "nosniff")
                .contentLength(file.bytes().length).body(file.bytes());
    }
}
