package com.agricontract.user.application.usecase;

public interface DeleteMyKycDocumentUseCase {
    void execute(String userId, String documentId);
}
