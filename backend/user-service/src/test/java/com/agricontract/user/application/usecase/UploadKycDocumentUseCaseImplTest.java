package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentUpload;
import com.agricontract.user.application.exception.KycFileInvalidException;
import com.agricontract.user.application.exception.KycFileTooLargeException;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.ProcessedFileEventRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.testsupport.DirectTransactionRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;

// The contract's 400 / 413 of uploadMyKycDocument (#748), refused before the profile is read or a byte is sent.
@ExtendWith(MockitoExtension.class)
class UploadKycDocumentUseCaseImplTest {

    @Mock private UserProfileRepository userProfileRepository;
    @Mock private KycDocumentRepository documents;
    @Mock private OrganizationMembershipRepository memberships;
    @Mock private OrganizationRepository organizations;
    @Mock private ProcessedFileEventRepository processedFileEvents;
    @Mock private KycFileStore fileStore;

    private UploadKycDocumentUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new UploadKycDocumentUseCaseImpl(userProfileRepository, documents, memberships, organizations,
                processedFileEvents, fileStore,
                new DirectTransactionRunner(), Clock.fixed(Instant.parse("2026-12-19T03:00:00Z"), ZoneOffset.UTC));
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/gif", "text/plain", "application/octet-stream", ""})
    void otherContentTypes_areRefused(String contentType) {
        assertRefused(upload(KycDocumentType.BUSINESS_LICENSE, UUID.randomUUID().toString(), contentType, 10),
                KycFileInvalidException.class);
    }

    @Test
    void contentTypeParameters_andCase_areAccepted() {
        assertThat(UploadKycDocumentUseCaseImpl.validate(upload(KycDocumentType.OTHER, UUID.randomUUID().toString(),
                "Application/PDF; charset=binary", 10))).isEqualTo("application/pdf");
    }

    @Test
    void missingContentLength_isRefused() {
        assertRefused(upload(KycDocumentType.OTHER, UUID.randomUUID().toString(), "image/png", -1),
                KycFileInvalidException.class);
    }

    @Test
    void over10MiB_is413_exactly10MiBPasses() {
        assertRefused(upload(KycDocumentType.OTHER, UUID.randomUUID().toString(), "image/jpeg",
                10L * 1024 * 1024 + 1), KycFileTooLargeException.class);
        assertThat(UploadKycDocumentUseCaseImpl.validate(upload(KycDocumentType.OTHER, UUID.randomUUID().toString(),
                "image/jpeg", 10L * 1024 * 1024))).isEqualTo("image/jpeg");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "key-1", "not-a-uuid-at-all-not-a-uuid-at-all"})
    void idempotencyKeyMustBeAUuid(String key) {
        assertRefused(upload(KycDocumentType.OTHER, key, "image/png", 10), KycFileInvalidException.class);
    }

    @Test
    void missingKeyOrType_isRefused() {
        assertRefused(upload(KycDocumentType.OTHER, null, "image/png", 10), KycFileInvalidException.class);
        assertRefused(upload(null, UUID.randomUUID().toString(), "image/png", 10), KycFileInvalidException.class);
    }

    private void assertRefused(KycDocumentUpload upload, Class<? extends RuntimeException> type) {
        assertThatThrownBy(() -> useCase.execute(upload)).isInstanceOf(type);
        verifyNoInteractions(userProfileRepository, documents, fileStore);
    }

    private static KycDocumentUpload upload(KycDocumentType type, String key, String contentType, long length) {
        return new KycDocumentUpload("seller-1", type, key, contentType, length,
                new ByteArrayInputStream(new byte[0]));
    }
}
