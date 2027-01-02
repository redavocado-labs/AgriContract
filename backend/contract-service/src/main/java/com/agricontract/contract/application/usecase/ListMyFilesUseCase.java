package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.ContractReadViews.FileKind;
import com.agricontract.contract.application.dto.MyWorkViews.FileRow;
import com.agricontract.contract.application.dto.PagedResult;
import com.agricontract.contract.application.port.MyWorkReader;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.domain.repository.PageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * listMyFiles (#1051): the files of every contract of the caller, newest first. The same sources as listContractFiles:
 * only milestone evidence until contract documents (#235); the other kinds are an empty page.
 */
@Service
@RequiredArgsConstructor
public class ListMyFilesUseCase {
    private final MyWorkReader reader;
    private final TransactionRunner transactions;

    public PagedResult<FileRow> execute(String userId, String text, FileKind kind, int pageNumber, int size) {
        PageQuery page = PageQuery.strict(pageNumber, size);
        if (kind != null && kind != FileKind.MILESTONE_EVIDENCE) {
            return PagedResult.of(List.of(), page, 0);
        }
        return transactions.inTransaction(() -> {
            var found = reader.files(userId, text, page.page(), page.size());
            return PagedResult.of(found.content(), page, found.totalElements());
        });
    }
}
