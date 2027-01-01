package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.ContractReadViews.FileKind;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.ContractReadAccess;
import com.agricontract.contract.domain.model.milestone.MilestoneEvidenceFile;
import com.agricontract.contract.domain.repository.MilestoneEvidenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

/**
 * listContractFiles (#1052): the files of one contract, newest first, metadata only. Only milestone evidence for now:
 * contract documents come with #235, and inspection.report_confirmed names no file. A file uploaded before its type
 * and size were kept cannot fill a row, so it is left out; the milestone still lists it.
 */
@Service
@RequiredArgsConstructor
public class ListContractFilesUseCase {
    static final Set<String> STAFF = Set.of("ARBITRATOR");

    private final ContractReadAccess access;
    private final MilestoneEvidenceRepository evidence;
    private final TransactionRunner transactions;

    /** kind null: every kind. */
    public List<MilestoneEvidenceFile> execute(String contractId, FileKind kind, String actorId, Set<String> roles) {
        return transactions.inTransaction(() -> {
            access.require(contractId, actorId, roles, STAFF);
            if (kind != null && kind != FileKind.MILESTONE_EVIDENCE) {
                return List.<MilestoneEvidenceFile>of();
            }
            return evidence.findByContractId(contractId).stream().filter(MilestoneEvidenceFile::hasMetadata).toList();
        });
    }
}
