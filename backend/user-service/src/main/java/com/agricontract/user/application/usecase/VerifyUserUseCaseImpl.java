package com.agricontract.user.application.usecase;

import com.agricontract.user.domain.repository.KycDecisionRepository;
import com.agricontract.user.domain.model.KycDecision;
import com.agricontract.user.application.dto.KycDecisionResponse;
import com.agricontract.user.application.dto.VerifyUserCommand;
import com.agricontract.user.application.port.KycResultPublisher;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
public class VerifyUserUseCaseImpl implements VerifyUserUseCase {
    private final UserProfileRepository userProfileRepository;
    private final KycResultPublisher kycResultPublisher;
    private final Clock clock;
    private final TransactionRunner transactionRunner;
    private final KycDocumentRepository kycDocuments;
    private final KycDecisionRepository decisions;

    @Override
    public KycDecisionResponse execute(VerifyUserCommand command) {
        return transactionRunner.inTransaction(() -> verify(command));
    }

    private KycDecisionResponse verify(VerifyUserCommand command) {
        UserProfile profile = userProfileRepository.findById(new UserId(command.targetUserId()))
                .orElseThrow(() -> new NoSuchElementException("User not found: " + command.targetUserId()));

        // A document removed after this read bumps the profile version, so the update below then fails (#748).
        boolean readyLicense = kycDocuments.existsReadyActive(command.targetUserId(), KycDocumentType.BUSINESS_LICENSE);
        profile.verify(command.actorId(), Instant.now(clock).truncatedTo(ChronoUnit.MICROS),
                command.authorizationExpiresAt(), readyLicense);

        UserProfile saved = userProfileRepository.update(profile);
        decisions.append(KycDecision.latestOf(saved));
        // Same transaction as the update: a 409 or a rollback leaves no command behind.
        kycResultPublisher.decided(saved);
        return KycDecisionResponse.from(saved);
    }
}
