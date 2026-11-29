package com.agricontract.inspection.domain.model;

import static com.agricontract.inspection.domain.model.HashMaterialValidation.hash;
import static com.agricontract.inspection.domain.model.HashMaterialValidation.require;
import static com.agricontract.inspection.domain.model.HashMaterialValidation.timestamp;
import static com.agricontract.inspection.domain.model.HashMaterialValidation.uuid;

/** Exactly the design's hash projection. Workflow supplies authoritative identity/evidence. */
public record ReportCommitment(
        String reportId,
        String contractId,
        String milestoneId,
        InspectionTier tier,
        String reportFileHash,
        String resultHash,
        String sourceTimestamp,
        SourceIdentity actorOrSourceIdentity) {
    public sealed interface SourceIdentity permits InspectorIdentity, ExternalIdentity {}
    public record InspectorIdentity(String inspectorId) implements SourceIdentity {
        public InspectorIdentity { uuid(inspectorId); }
    }
    /** D124: exact commission string, without case, whitespace or Unicode normalization. */
    public record ExternalIdentity(String org, String confirmedByOperatorId) implements SourceIdentity {
        public ExternalIdentity {
            require(org != null && !org.isBlank(), "Commission organisation required");
            uuid(confirmedByOperatorId);
        }
    }
    /** Preserve the established Level 1.5 caller representation. */
    public ReportCommitment(String reportId, String contractId, String milestoneId, InspectionTier tier,
            String reportFileHash, String resultHash, String sourceTimestamp, String inspectorId) {
        this(reportId, contractId, milestoneId, tier, reportFileHash, resultHash, sourceTimestamp,
                new InspectorIdentity(inspectorId));
    }
    public ReportCommitment {
        uuid(reportId);
        uuid(contractId);
        uuid(milestoneId);
        require(tier != null, "Inspection tier required");
        hash(reportFileHash);
        hash(resultHash);
        if (tier == InspectionTier.LEVEL_1_5) {
            timestamp(sourceTimestamp);
            require(actorOrSourceIdentity instanceof InspectorIdentity, "Inspector identity required");
        } else {
            require(actorOrSourceIdentity instanceof ExternalIdentity, "D124 external identity required");
            require(sourceTimestamp != null && sourceTimestamp.matches(
                    "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{6}Z"), "UTC microsecond timestamp required");
            try { java.time.LocalDateTime.parse(sourceTimestamp, java.time.format.DateTimeFormatter
                    .ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSSSS'Z'").withResolverStyle(java.time.format.ResolverStyle.STRICT)); }
            catch (java.time.DateTimeException invalid) { throw new IllegalArgumentException("Invalid source timestamp"); }
        }
    }
}
