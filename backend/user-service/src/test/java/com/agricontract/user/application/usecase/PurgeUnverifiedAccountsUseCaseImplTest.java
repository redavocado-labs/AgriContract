package com.agricontract.user.application.usecase;

import com.agricontract.user.application.exception.FileServiceUnavailableException;
import com.agricontract.user.application.exception.IdentityProviderUnavailableException;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.model.KycDocument;
import com.agricontract.user.domain.model.UnverifiedAccountPolicy;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.EmailVerificationChallengeRepository;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.PhoneRecoveryRepository;
import com.agricontract.user.domain.repository.PhoneVerificationChallengeRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.testsupport.DirectTransactionRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PurgeUnverifiedAccountsUseCaseImplTest {
    private static final Instant NOW = Instant.parse("2026-11-20T08:00:00Z");

    @Mock private IdentityAccounts accounts;
    @Mock private UserProfileRepository profiles;
    @Mock private EmailVerificationChallengeRepository challenges;
    @Mock private PhoneVerificationChallengeRepository phoneChallenges;
    @Mock private PhoneRecoveryRepository phoneRecoveries;
    @Mock private KycDocumentRepository documents;
    @Mock private KycFileStore fileStore;

    private PurgeUnverifiedAccountsUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new PurgeUnverifiedAccountsUseCaseImpl(accounts, profiles, challenges, phoneChallenges,
                phoneRecoveries, documents, fileStore,
                new UnverifiedAccountPolicy(Duration.ofHours(24)), Clock.fixed(NOW, ZoneOffset.UTC),
                new DirectTransactionRunner());
    }

    @Test
    void asksForAccountsCreatedMoreThan24HoursAgo() {
        useCase.execute();

        verify(accounts).unverifiedSelfRegisteredCreatedBefore(NOW.minus(Duration.ofHours(24)));
    }

    @Test
    void keycloakUnavailable_deletesNothing() {
        when(accounts.unverifiedSelfRegisteredCreatedBefore(any()))
                .thenThrow(new IdentityProviderUnavailableException("down", null));

        assertThat(useCase.execute()).isZero();
        verify(profiles, never()).deleteById(any());
    }

    @Test
    void profileRowsGoBeforeTheKeycloakAccount() {
        // Keycloak last: if it fails, the transaction rolls the profile delete back and the next run retries.
        when(accounts.unverifiedSelfRegisteredCreatedBefore(any())).thenReturn(List.of("u1"));
        when(profiles.findByIdForUpdate(new UserId("u1"))).thenReturn(Optional.of(profile("u1")));

        assertThat(useCase.execute()).isEqualTo(1);

        InOrder order = inOrder(profiles, challenges, accounts);
        order.verify(profiles).findByIdForUpdate(new UserId("u1"));
        order.verify(challenges).deleteByUserId("u1");
        order.verify(profiles).deleteById(new UserId("u1"));
        order.verify(accounts).delete("u1");
    }

    @Test
    void oneFailure_doesNotStopTheOthers() {
        when(accounts.unverifiedSelfRegisteredCreatedBefore(any())).thenReturn(List.of("u1", "u2"));
        when(profiles.findByIdForUpdate(any())).thenReturn(Optional.empty());
        doThrow(new IdentityProviderUnavailableException("down", null)).when(accounts).delete("u1");

        assertThat(useCase.execute()).isEqualTo(1);
        verify(accounts).delete("u2");
    }

    @Test
    void verifiedHere_isKept_andKeycloakIsToldAgain() {
        UserProfile verified = profile("u1");
        verified.markEmailVerified("u1@example.test", NOW.minusSeconds(60));
        when(accounts.unverifiedSelfRegisteredCreatedBefore(any())).thenReturn(List.of("u1"));
        when(profiles.findByIdForUpdate(new UserId("u1"))).thenReturn(Optional.of(verified));

        assertThat(useCase.execute()).isZero();

        verify(accounts).markEmailVerified("u1");
        verify(accounts, never()).delete(any());
        verify(profiles, never()).deleteById(any());
    }

    @Test
    void documentsGoFirst_fileBeforeRow_thenTheAccount() {
        KycDocument document = document("d1");
        candidateWithDocuments(document);

        assertThat(useCase.execute()).isEqualTo(1);

        assertThat(document.isRemoved()).isTrue();
        InOrder order = inOrder(fileStore, documents, profiles, accounts);
        order.verify(fileStore).delete("d1");
        order.verify(documents).update(document);
        order.verify(documents).deleteAllByUser("u1");
        order.verify(profiles).deleteById(new UserId("u1"));
        order.verify(accounts).delete("u1");
    }

    @Test
    void fileServiceDown_keepsTheAccount() {
        candidateWithDocuments(document("d1"));
        doThrow(new FileServiceUnavailableException("down")).when(fileStore).delete("d1");

        assertThat(useCase.execute()).isZero();
        assertAccountKept();
        verify(documents, never()).update(any());
    }

    @Test
    void legalHold_keepsTheAccount() {
        candidateWithDocuments(document("d1"));
        doThrow(new KycDocumentConflictException(KycDocumentConflictException.LEGAL_HOLD, "held"))
                .when(fileStore).delete("d1");

        assertThat(useCase.execute()).isZero();
        assertAccountKept();
    }

    @Test
    void keycloakDown_afterTheFilesWent_leavesNoDocumentListed() {
        KycDocument document = document("d1");
        candidateWithDocuments(document);
        doThrow(new IdentityProviderUnavailableException("down", null)).when(accounts).delete("u1");

        assertThat(useCase.execute()).isZero();
        assertThat(document.isRemoved()).isTrue();
        verify(documents).update(document);
    }

    @Test
    void documentUploadedMeanwhile_waitsForTheNextRun() {
        when(accounts.unverifiedSelfRegisteredCreatedBefore(any())).thenReturn(List.of("u1"));
        when(profiles.findByIdForUpdate(new UserId("u1"))).thenReturn(Optional.of(profile("u1")));
        when(documents.countActive("u1")).thenReturn(1L);

        assertThat(useCase.execute()).isZero();
        assertAccountKept();
    }

    @Test
    void verifiedBeforeTheLock_keepsTheDocuments() {
        UserProfile verified = profile("u1");
        verified.markEmailVerified("u1@example.test", NOW.minusSeconds(60));
        when(accounts.unverifiedSelfRegisteredCreatedBefore(any())).thenReturn(List.of("u1"));
        when(profiles.findByIdForUpdate(new UserId("u1"))).thenReturn(Optional.of(verified));
        when(documents.findActiveByUser("u1")).thenReturn(List.of(document("d1")));

        assertThat(useCase.execute()).isZero();
        assertAccountKept();
        verify(fileStore, never()).delete(any());
    }

    private void candidateWithDocuments(KycDocument document) {
        when(accounts.unverifiedSelfRegisteredCreatedBefore(any())).thenReturn(List.of("u1"));
        when(profiles.findByIdForUpdate(new UserId("u1"))).thenReturn(Optional.of(profile("u1")));
        when(documents.findActiveByUser("u1")).thenReturn(List.of(document));
        when(documents.findActive("u1", document.getDocumentId())).thenReturn(Optional.of(document));
    }

    private void assertAccountKept() {
        verify(documents, never()).deleteAllByUser(any());
        verify(profiles, never()).deleteById(any());
        verify(accounts, never()).delete(any());
    }

    private static KycDocument document(String documentId) {
        return KycDocument.uploaded(documentId, "u1", KycDocumentType.BUSINESS_LICENSE, "application/pdf", 1024,
                "key-" + documentId, NOW.minus(Duration.ofHours(25)));
    }

    private static UserProfile profile(String userId) {
        return UserProfile.create(new UserId(userId), "HTX Ca Phe", Role.BUYER,
                new ContactInfo(userId + "@example.test", null, null));
    }
}
