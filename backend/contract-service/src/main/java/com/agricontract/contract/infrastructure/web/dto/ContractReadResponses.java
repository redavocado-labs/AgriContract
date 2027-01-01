package com.agricontract.contract.infrastructure.web.dto;

import com.agricontract.contract.application.dto.ContractReadViews;
import com.agricontract.contract.domain.model.milestone.MilestoneEvidenceFile;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/** Response bodies of the read operations of one contract (golden-flow-api.yaml, #1052). Every key is always present. */
public final class ContractReadResponses {
    private ContractReadResponses() {
    }

    /** ContractFileRow. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record FileRow(String fileId, String kind, String milestoneId, String fileName, String contentType,
                          long sizeBytes, String status, String createdAt) {
        public static FileRow from(MilestoneEvidenceFile f) {
            return new FileRow(f.fileId(), ContractReadViews.FileKind.MILESTONE_EVIDENCE.name(), f.milestoneId(),
                    f.fileName(), f.contentType(), f.sizeBytes(), f.scanStatus().name(), f.uploadedAt().toString());
        }
    }

    /** ContractTimelineEntry. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record TimelineEntry(String at, String type, String actor, Integer milestoneIndex, String amount) {
        public static TimelineEntry from(ContractReadViews.TimelineEntry e) {
            return new TimelineEntry(e.at().toString(), e.type().name(), e.actor().name(), e.milestoneIndex(),
                    e.amount() == null ? null : e.amount().wire());
        }
    }

    /** An item of ContractTermsRevisionList. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record TermsRevision(String revisedAt, String revisedBy, List<TermsChange> changes) {
        public static TermsRevision from(ContractReadViews.TermsRevisionView r) {
            return new TermsRevision(r.revisedAt().toString(), r.revisedBy().name(), r.changes().stream()
                    .map(c -> new TermsChange(c.field(), c.from(), c.to())).toList());
        }
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record TermsChange(String field, String from, String to) {
    }

    /** ContractContact. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Contact(String organizationName, String phone, String address) {
        public static Contact from(ContractReadViews.CounterpartyContact c) {
            return new Contact(c.organizationName(), c.phone(), c.address());
        }
    }
}
