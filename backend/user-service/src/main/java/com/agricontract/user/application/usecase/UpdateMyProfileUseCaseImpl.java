package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.UpdateMyProfileCommand;
import com.agricontract.user.application.dto.UserProfileResponse;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.MyProfiles;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.NoSuchElementException;

/**
 * updateMyProfile (#911): phone, address, province and about, without a new KYC review. The name, tax code and business
 * type are not editable here. An organization keeps the address it was approved with. A repeat of the same
 * Idempotency-Key answers the profile as it is now.
 */
@Service
@RequiredArgsConstructor
public class UpdateMyProfileUseCaseImpl implements UpdateMyProfileUseCase {

    private static final String OPERATION = "UPDATE_MY_PROFILE";

    private final UserProfileRepository users;
    private final IdempotencyStore idempotency;
    private final TransactionRunner transactions;
    private final MyProfiles myProfiles;

    @Override
    public UserProfileResponse execute(UpdateMyProfileCommand c) {
        return transactions.inTransaction(() -> {
            UserProfile profile = users.findByIdForUpdate(new UserId(c.userId()))
                    .orElseThrow(() -> new NoSuchElementException("User not found: " + c.userId()));
            IdempotencyStore.Outcome claimed = idempotency.claim(c.userId(), OPERATION, c.idempotencyKey(),
                    RequestFingerprint.of(part(c.phone()), part(c.address()), part(c.province()), part(c.about())));
            if (claimed == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (claimed == IdempotencyStore.Outcome.REPLAY) {
                return myProfiles.of(profile);
            }
            profile.edit(c.phone(), c.address(), c.province(), c.about());
            return myProfiles.of(users.update(profile));
        });
    }

    // "not sent" and "sent empty" are different requests
    private static String part(String value) {
        return value == null ? "-" : "=" + value;
    }
}
