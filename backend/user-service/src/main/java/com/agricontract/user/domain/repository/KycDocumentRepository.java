package com.agricontract.user.domain.repository;

import java.util.Map;
import java.util.Collection;
import com.agricontract.user.domain.model.KycDocument;
import com.agricontract.user.domain.model.vo.KycDocumentType;

import java.util.List;
import java.util.Optional;

public interface KycDocumentRepository {

    // Insert only. Caller's transaction. A second document with the same (userId, idempotencyKey) or documentId
    // raises DuplicateKycDocumentException.
    void insert(KycDocument document);

    // Scan result or removal of an existing document. Caller's transaction.
    void update(KycDocument document);

    // Removed documents included: a key is answered with its first file for good.
    Optional<KycDocument> findByUserAndKey(String userId, String idempotencyKey);

    // Not removed, newest first.
    List<KycDocument> findActiveByUser(String userId);

    // Not removed and of this user; another user's document is absent, never "forbidden".
    Optional<KycDocument> findActive(String userId, String documentId);

    // SELECT ... FOR UPDATE by documentId (removed included), or the gap where it would be. Caller's transaction.
    Optional<KycDocument> lockById(String documentId);

    long countActive(String userId);

    // Documents not removed, per user; a user without any is absent.
    Map<String, Long> countActiveByUsers(Collection<String> userIds);

    boolean existsReadyActive(String userId, KycDocumentType type);

    // Every row of the user, removed ones included; the files are the caller's concern. Caller's transaction.
    void deleteAllByUser(String userId);
}
