package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentResponse;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

// listMyKycDocuments (#748): the caller's own documents, newest first; removed ones are left out.
@Service
@RequiredArgsConstructor
public class ListMyKycDocumentsUseCaseImpl implements ListMyKycDocumentsUseCase {

    private final KycDocumentRepository documents;

    @Override
    public List<KycDocumentResponse> execute(String userId) {
        return documents.findActiveByUser(userId).stream().map(KycDocumentResponse::from).toList();
    }
}
