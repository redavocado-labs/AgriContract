package com.agricontract.user.application.usecase;

import java.util.Map;
import com.agricontract.user.domain.repository.UserProfileRepository.KycQueueFilter;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.application.dto.KycQueueResult;
import com.agricontract.user.application.dto.KycQueueItemResponse;
import com.agricontract.user.application.dto.ListUsersByVerificationStatusCommand;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.agricontract.user.domain.repository.UserProfileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ListUsersByVerificationStatusUseCaseImplTest {

    @Mock private UserProfileRepository userProfileRepository;
    @Mock private KycDocumentRepository documents;

    @InjectMocks private ListUsersByVerificationStatusUseCaseImpl useCase;

    private UserProfile pendingProfile() {
        return UserProfile.create(new UserId("seller-1"), "HTX Ca Phe",
                Role.SELLER, new ContactInfo("seller@agricontract.test", null, null));
    }

    @Test
    void noStatus_isThePendingQueue_oldestFirst_withCounts() {
        KycQueueFilter everyone = new KycQueueFilter(null, null);
        when(userProfileRepository.findKycQueue(VerificationStatus.PENDING, everyone, false, 0, 20))
                .thenReturn(List.of(pendingProfile()));
        when(userProfileRepository.countKycQueue(everyone))
                .thenReturn(Map.of(VerificationStatus.PENDING, 1L, VerificationStatus.REJECTED, 4L));
        when(documents.countActiveByUsers(List.of("seller-1"))).thenReturn(Map.of("seller-1", 2L));

        KycQueueResult result = useCase.execute(
                new ListUsersByVerificationStatusCommand(null, " ", null, false, 0, 20));

        assertThat(result.rows().content()).extracting(KycQueueItemResponse::userId).containsExactly("seller-1");
        assertThat(result.rows().content()).extracting(KycQueueItemResponse::documentCount).containsExactly(2L);
        assertThat(result.rows().totalElements()).isEqualTo(1);
        assertThat(result.statusCounts()).containsEntry(VerificationStatus.REJECTED, 4L);
    }

    @Test
    void filtersSortAndPage_reachTheRepository() {
        KycQueueFilter filter = new KycQueueFilter("Ca phe", Role.SELLER);
        when(userProfileRepository.findKycQueue(VerificationStatus.REJECTED, filter, true, 2, 5)).thenReturn(List.of());
        when(userProfileRepository.countKycQueue(filter)).thenReturn(Map.of(VerificationStatus.REJECTED, 10L));

        KycQueueResult result = useCase.execute(
                new ListUsersByVerificationStatusCommand(VerificationStatus.REJECTED, " Ca phe ", Role.SELLER, true, 2, 5));

        assertThat(result.rows().content()).isEmpty();
        assertThat(result.rows().page()).isEqualTo(2);
        assertThat(result.rows().size()).isEqualTo(5);
        assertThat(result.rows().totalElements()).isEqualTo(10);
    }
}
