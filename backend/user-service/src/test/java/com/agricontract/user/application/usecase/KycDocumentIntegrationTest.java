package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentFile;
import com.agricontract.user.application.dto.KycDocumentReadCommand;
import com.agricontract.user.application.dto.KycDocumentResponse;
import com.agricontract.user.application.dto.KycDocumentUpload;
import com.agricontract.user.application.dto.KycFileScan;
import com.agricontract.user.application.dto.VerifyUserCommand;
import com.agricontract.user.application.exception.FileServiceUnavailableException;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.domain.exception.ConcurrentProfileUpdateException;
import com.agricontract.user.domain.exception.InvalidVerificationTransitionException;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.KycDocumentNotFoundException;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.KycDocumentStatus;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * KYC documents (#748) against real MySQL (Flyway V12) with file-service mocked: upload, scan result, the READY
 * BUSINESS_LICENSE rule of verifyUser and resubmitMyKyc, the limits, removal and the OPERATOR's audited reads.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers(disabledWithoutDocker = true)
class KycDocumentIntegrationTest {

    private static final byte[] PDF = "%PDF-1.4 test".getBytes();

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private KycFileStore fileStore;

    @Autowired private UploadKycDocumentUseCase upload;
    @Autowired private ListMyKycDocumentsUseCase listMine;
    @Autowired private DownloadMyKycDocumentUseCase downloadMine;
    @Autowired private DeleteMyKycDocumentUseCase delete;
    @Autowired private ResubmitKycUseCase resubmit;
    @Autowired private ListKycDocumentsForReviewUseCase listForReview;
    @Autowired private DownloadKycDocumentForReviewUseCase downloadForReview;
    @Autowired private RecordKycFileScanUseCase recordScan;
    @Autowired private VerifyUserUseCase verifyUser;
    @Autowired private RejectUserUseCase rejectUser;
    @Autowired private UserProfileRepository userProfileRepository;
    @Autowired private KycDocumentRepository documents;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactionTemplate;

    private String userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID().toString();
        UserProfile profile = UserProfile.create(new UserId(userId), "HTX Ca Phe", Role.SELLER,
                new ContactInfo(userId + "@agricontract.test", null, null));
        profile.markEmailVerified(userId + "@agricontract.test", Instant.parse("2026-10-01T00:00:00Z")); // D45
        userProfileRepository.save(profile);
        // file-service answers every new key with a new file, a repeat of a key with the same file
        when(fileStore.store(anyString(), anyString(), anyString(), anyLong(), any())).thenAnswer(inv ->
                new KycFileStore.StoredFile(UUID.nameUUIDFromBytes((inv.getArgument(0) + ":" + inv.getArgument(1))
                        .getBytes()).toString(), "PROCESSING"));
    }

    @Test
    void upload_thenReadyScan_thenVerify() {
        KycDocumentResponse document = upload(KycDocumentType.BUSINESS_LICENSE, key());
        assertThat(document.status()).isEqualTo(KycDocumentStatus.PROCESSING);
        assertThat(document.contentType()).isEqualTo("application/pdf");
        assertThat(document.sizeBytes()).isEqualTo(PDF.length);
        verify(fileStore).confirmAttached(document.documentId());

        // not READY yet: the OPERATOR cannot verify
        assertConflict(() -> verifyProfile(), KycDocumentConflictException.DOCUMENTS_MISSING);

        recordScan.execute(ready(document.documentId()));
        assertThat(listMine.execute(userId)).singleElement()
                .satisfies(d -> assertThat(d.status()).isEqualTo(KycDocumentStatus.READY));

        verifyProfile();
        assertThat(status()).isEqualTo(VerificationStatus.VERIFIED);
        // verified: the documents no longer change
        assertConflict(() -> upload(KycDocumentType.OTHER, key()), KycDocumentConflictException.PROFILE_VERIFIED);
        assertConflict(() -> delete.execute(userId, document.documentId()),
                KycDocumentConflictException.PROFILE_VERIFIED);
    }

    @Test
    void onlyAReadyBusinessLicense_counts() {
        KycDocumentResponse letter = upload(KycDocumentType.AUTHORIZATION_LETTER, key());
        recordScan.execute(ready(letter.documentId()));
        KycDocumentResponse failed = upload(KycDocumentType.BUSINESS_LICENSE, key());
        recordScan.execute(failedScan(failed.documentId()));

        assertConflict(() -> verifyProfile(), KycDocumentConflictException.DOCUMENTS_MISSING);
        assertThat(status()).isEqualTo(VerificationStatus.PENDING);
    }

    @Test
    void scanThatArrivesBeforeTheUploadRecordsIt_isApplied() {
        String key = key();
        String fileId = UUID.nameUUIDFromBytes((userId + ":" + key).getBytes()).toString();
        recordScan.execute(ready(fileId));

        KycDocumentResponse document = upload(KycDocumentType.BUSINESS_LICENSE, key);

        assertThat(document.status()).isEqualTo(KycDocumentStatus.READY);
        verifyProfile();
    }

    @Test
    void sameScanEventTwice_appliedOnce_laterResultIgnored() {
        KycDocumentResponse document = upload(KycDocumentType.BUSINESS_LICENSE, key());
        KycFileScan readyScan = ready(document.documentId());
        recordScan.execute(readyScan);
        recordScan.execute(readyScan);
        recordScan.execute(failedScan(document.documentId()));

        assertThat(documents.findActive(userId, document.documentId()).orElseThrow().getStatus())
                .isEqualTo(KycDocumentStatus.READY);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_file_events WHERE file_id = ?", Long.class,
                document.documentId())).isEqualTo(2);
    }

    @Test
    void scanOfAnotherServicesFile_onlyLeavesTheRecord() {
        String fileId = UUID.randomUUID().toString();

        recordScan.execute(ready(fileId));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM kyc_document WHERE document_id = ?", Long.class,
                fileId)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_file_events WHERE file_id = ?", Long.class,
                fileId)).isOne();
    }

    @Test
    void repeatOfTheKey_answersTheRecordedDocument_withoutStoringAgain() {
        String key = key();
        KycDocumentResponse first = upload(KycDocumentType.BUSINESS_LICENSE, key);
        KycDocumentResponse second = upload(KycDocumentType.BUSINESS_LICENSE, key);

        assertThat(second.documentId()).isEqualTo(first.documentId());
        verify(fileStore, times(1)).store(eq(userId), eq(key), anyString(), anyLong(), any());
        // a retry finishes a confirmation that failed
        verify(fileStore, times(2)).confirmAttached(first.documentId());
        assertThat(listMine.execute(userId)).hasSize(1);
    }

    @Test
    void fileServiceDown_recordsNothing() {
        when(fileStore.store(anyString(), anyString(), anyString(), anyLong(), any()))
                .thenThrow(new FileServiceUnavailableException("down"));

        assertThatThrownBy(() -> upload(KycDocumentType.BUSINESS_LICENSE, key()))
                .isInstanceOf(FileServiceUnavailableException.class);
        assertThat(listMine.execute(userId)).isEmpty();
    }

    @Test
    void atMostTenDocuments_aRemovedOneFreesItsPlace() {
        List<KycDocumentResponse> uploaded = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            uploaded.add(upload(KycDocumentType.OTHER, key()));
        }
        assertConflict(() -> upload(KycDocumentType.OTHER, key()), KycDocumentConflictException.LIMIT_REACHED);

        delete.execute(userId, uploaded.get(0).documentId());

        upload(KycDocumentType.OTHER, key());
        assertThat(listMine.execute(userId)).hasSize(10);
    }

    @Test
    void remove_deletesTheBytes_hidesTheDocument_andKeepsItsKey() {
        String key = key();
        KycDocumentResponse document = upload(KycDocumentType.BUSINESS_LICENSE, key);

        delete.execute(userId, document.documentId());

        verify(fileStore).delete(document.documentId());
        assertThat(listMine.execute(userId)).isEmpty();
        assertThatThrownBy(() -> downloadMine.execute(userId, document.documentId()))
                .isInstanceOf(KycDocumentNotFoundException.class);
        assertThatThrownBy(() -> delete.execute(userId, document.documentId()))
                .isInstanceOf(KycDocumentNotFoundException.class);
        // the key stays bound to the removed file, never to another one
        assertThat(upload(KycDocumentType.BUSINESS_LICENSE, key).documentId()).isEqualTo(document.documentId());
        assertThat(listMine.execute(userId)).isEmpty();
    }

    @Test
    void removalCommittedAfterVerifyReadTheDocuments_failsTheVerify() {
        KycDocumentResponse license = upload(KycDocumentType.BUSINESS_LICENSE, key());
        recordScan.execute(ready(license.documentId()));
        long versionBefore = version();

        // the verify has loaded the profile and seen the license; the removal commits before its update
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            UserProfile stale = userProfileRepository.findById(new UserId(userId)).orElseThrow();
            boolean readyLicense = documents.existsReadyActive(userId, KycDocumentType.BUSINESS_LICENSE);
            inOtherThread(() -> delete.execute(userId, license.documentId()));
            stale.verify("operator-1", Instant.parse("2026-10-07T03:00:00Z"), null, readyLicense);
            userProfileRepository.update(stale);
        })).isInstanceOf(ConcurrentProfileUpdateException.class);

        assertThat(version()).isEqualTo(versionBefore + 1);
        assertThat(status()).isEqualTo(VerificationStatus.PENDING);
        assertConflict(() -> verifyProfile(), KycDocumentConflictException.DOCUMENTS_MISSING);
    }

    @Test
    void someoneElsesDocument_isNotFound() {
        KycDocumentResponse document = upload(KycDocumentType.BUSINESS_LICENSE, key());
        recordScan.execute(ready(document.documentId()));
        String other = UUID.randomUUID().toString();

        assertThatThrownBy(() -> downloadMine.execute(other, document.documentId()))
                .isInstanceOf(KycDocumentNotFoundException.class);
        assertThatThrownBy(() -> downloadForReview.execute(
                new KycDocumentReadCommand(other, document.documentId(), "operator-1", "OPERATOR")))
                .isInstanceOf(KycDocumentNotFoundException.class);
    }

    @Test
    void download_onlyOnceReady() {
        KycDocumentResponse document = upload(KycDocumentType.BUSINESS_LICENSE, key());
        assertConflict(() -> downloadMine.execute(userId, document.documentId()),
                KycDocumentConflictException.FILE_NOT_READY);

        recordScan.execute(failedScan(document.documentId()));
        assertConflict(() -> downloadMine.execute(userId, document.documentId()),
                KycDocumentConflictException.FILE_REJECTED);
        assertConflict(() -> downloadForReview.execute(
                        new KycDocumentReadCommand(userId, document.documentId(), "operator-1", "OPERATOR")),
                KycDocumentConflictException.FILE_NOT_READY);
        assertThat(auditRows()).isEmpty();
    }

    @Test
    void operatorReads_areAudited_oneRowEach() {
        KycDocumentResponse document = upload(KycDocumentType.BUSINESS_LICENSE, key());
        recordScan.execute(ready(document.documentId()));
        when(fileStore.open(document.documentId())).thenReturn(new KycFileStore.FileContent("application/pdf",
                PDF.length, new ByteArrayInputStream(PDF)));

        assertThat(listForReview.execute(new KycDocumentReadCommand(userId, null, "operator-1", "OPERATOR")))
                .singleElement().satisfies(d -> assertThat(d.documentId()).isEqualTo(document.documentId()));
        KycDocumentFile file = downloadForReview.execute(
                new KycDocumentReadCommand(userId, document.documentId(), "operator-2", "OPERATOR"));

        assertThat(file.contentType()).isEqualTo("application/pdf");
        assertThat(file.fileName()).isEqualTo("business-license-" + document.documentId() + ".pdf");
        assertThat(auditRows()).extracting(row -> row.get("resource_type") + ":" + row.get("resource_id")
                        + ":" + row.get("actor_id"))
                .containsExactly("KYC_DOCUMENT_LIST:" + userId + ":operator-1",
                        "KYC_DOCUMENT:" + document.documentId() + ":operator-2");
    }

    @Test
    void reviewListOfAnUnknownUser_isNotFoundAndNotAudited() {
        assertThatThrownBy(() -> listForReview.execute(
                new KycDocumentReadCommand(UUID.randomUUID().toString(), null, "operator-1", "OPERATOR")))
                .isInstanceOf(java.util.NoSuchElementException.class);
        assertThat(auditRows()).isEmpty();
    }

    @Test
    void resubmit_needsRejectedAndAReadyLicense_andARepeatOfTheKeyIsAnsweredAgain() {
        rejectUser.execute(new com.agricontract.user.application.dto.RejectUserCommand(userId, "operator-1",
                "Giay phep mo"));
        String key = key();
        assertConflict(() -> resubmit.execute(userId, key), KycDocumentConflictException.DOCUMENTS_MISSING);

        KycDocumentResponse license = upload(KycDocumentType.BUSINESS_LICENSE, key());
        recordScan.execute(ready(license.documentId()));
        resubmit.execute(userId, key);
        assertThat(status()).isEqualTo(VerificationStatus.PENDING);

        resubmit.execute(userId, key);
        assertThatThrownBy(() -> resubmit.execute(userId, key()))
                .isInstanceOf(InvalidVerificationTransitionException.class);
        verifyProfile();
        assertThat(status()).isEqualTo(VerificationStatus.VERIFIED);
    }

    @Test
    void uploadWhileRejected_isAllowed() {
        rejectUser.execute(new com.agricontract.user.application.dto.RejectUserCommand(userId, "operator-1",
                "Thieu giay phep"));

        assertThat(upload(KycDocumentType.BUSINESS_LICENSE, key()).status()).isEqualTo(KycDocumentStatus.PROCESSING);
        verify(fileStore, never()).delete(anyString());
    }

    @Test
    void legalHoldOnRemoval_keepsTheDocument() {
        KycDocumentResponse document = upload(KycDocumentType.OTHER, key());
        doThrow(new KycDocumentConflictException(KycDocumentConflictException.LEGAL_HOLD, "hold"))
                .when(fileStore).delete(document.documentId());

        assertConflict(() -> delete.execute(userId, document.documentId()), KycDocumentConflictException.LEGAL_HOLD);
        assertThat(listMine.execute(userId)).hasSize(1);
    }

    private KycDocumentResponse upload(KycDocumentType type, String key) {
        return upload.execute(new KycDocumentUpload(userId, type, key, "application/pdf", PDF.length,
                new ByteArrayInputStream(PDF)));
    }

    private void verifyProfile() {
        verifyUser.execute(new VerifyUserCommand(userId, "operator-1", null));
    }

    private VerificationStatus status() {
        return userProfileRepository.findById(new UserId(userId)).orElseThrow().getVerificationStatus();
    }

    private long version() {
        return jdbc.queryForObject("SELECT version FROM user_profiles WHERE user_id = ?", Long.class, userId);
    }

    private List<Map<String, Object>> auditRows() {
        return jdbc.queryForList("SELECT resource_type, resource_id, actor_id FROM kyc_read_audit"
                + " WHERE resource_type LIKE 'KYC_DOCUMENT%' AND (resource_id = ? OR resource_id IN"
                + " (SELECT document_id FROM kyc_document WHERE user_id = ?)) ORDER BY id", userId, userId);
    }

    private static void assertConflict(Runnable call, String reason) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(KycDocumentConflictException.class,
                (Consumer<KycDocumentConflictException>) e -> assertThat(e.getReason()).isEqualTo(reason));
    }

    private static void inOtherThread(Runnable work) {
        Thread thread = new Thread(work);
        thread.start();
        try {
            thread.join(30_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }

    private static KycFileScan ready(String fileId) {
        return new KycFileScan(UUID.randomUUID().toString(), "file.ready", fileId, true, null);
    }

    private static KycFileScan failedScan(String fileId) {
        return new KycFileScan(UUID.randomUUID().toString(), "file.failed", fileId, false, "EICAR test signature");
    }
}
