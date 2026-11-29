package com.agricontract.inspection.infrastructure.files;

import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.port.Level2IntakeStore.ManualFile;
import com.agricontract.inspection.application.usecase.Level2ReportIntake;
import com.agricontract.inspection.application.usecase.ReviewLevel2Reports;
import com.agricontract.inspection.domain.service.InspectionHashes;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Reuses the existing File Service client, internal security and bounded READY download. */
@Component
public class Level2IntakeFiles implements Level2ReportIntake.ReadyFiles, ReviewLevel2Reports.ManualFiles {
    private final FileServiceClient files;
    public Level2IntakeFiles(FileServiceClient files) { this.files = files; }
    @Override public String hashReadyBytes(String fileId) {
        return InspectionHashes.calculateFileHash(files.getReady(fileId));
    }
    @Override public ManualFile upload(String commission, String actor, String key, String type, long length, InputStream body) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            var input = new DigestInputStream(body, digest);
            // File-service keys are actor-scoped. Namespace this operation away from Level 1.5 uploads.
            String upstreamKey = UUID.nameUUIDFromBytes(("level2:" + commission + ":" + key).getBytes(StandardCharsets.UTF_8)).toString();
            var stored = files.storeOnBehalfOf(actor, upstreamKey, type, length, input);
            // Replayed remote requests may not consume the body. Hash the same bounded supplied bytes in that case.
            input.transferTo(java.io.OutputStream.nullOutputStream());
            return new ManualFile(stored.fileId(), commission, actor, HexFormat.of().formatHex(digest.digest()), stored.status());
        } catch (java.io.IOException | java.security.NoSuchAlgorithmException invalid) {
            throw new FileServiceClient.Unavailable("Cannot store report evidence");
        }
    }
    @Override public void verifyReady(ManualFile file) {
        try {
            if (!file.reportFileHash().equals(hashReadyBytes(file.fileId())))
                throw new Level2IntakeException(400, "REPORT_FILE_NOT_UPLOADED");
        } catch (FileServiceClient.NotReady unavailable) { throw new Level2IntakeException(400, "REPORT_FILE_NOT_UPLOADED"); }
    }
}
