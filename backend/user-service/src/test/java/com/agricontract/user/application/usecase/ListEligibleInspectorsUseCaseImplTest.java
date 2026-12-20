package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.EligibleInspectorResponse;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.agricontract.user.domain.repository.UserProfileRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ListEligibleInspectorsUseCaseImplTest {

    private static final Instant NOW = Instant.parse("2026-10-24T03:00:00Z");
    private static final Instant EXPIRY = Instant.parse("2027-06-30T16:59:59.999Z");
    private final UserProfileRepository users = mock(UserProfileRepository.class);
    private final ListEligibleInspectorsUseCase useCase =
            new ListEligibleInspectorsUseCaseImpl(users, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void executeUsesCurrentClockAndMapsUserIdAndLicenceExpiryInRepositoryOrder() {
        when(users.findEligibleInspectors(NOW)).thenReturn(List.of(inspector("inspector-2", EXPIRY),
                inspector("inspector-1", null)));

        assertThat(useCase.execute()).containsExactly(
                new EligibleInspectorResponse("inspector-2", EXPIRY), new EligibleInspectorResponse("inspector-1", null));
        verify(users).findEligibleInspectors(NOW);
    }

    @Test
    void executeReturnsEmptyListForEmptyPool() {
        when(users.findEligibleInspectors(NOW)).thenReturn(List.of());

        assertThat(useCase.execute()).isEmpty();
        verify(users).findEligibleInspectors(NOW);
    }

    private static UserProfile inspector(String userId, Instant expiry) {
        return UserProfile.reconstitute(new UserId(userId), "Giam dinh", Role.INSPECTOR,
                new ContactInfo("i@example.com", null, null), VerificationStatus.VERIFIED, expiry,
                null, null, null, null, null, null);
    }
}
