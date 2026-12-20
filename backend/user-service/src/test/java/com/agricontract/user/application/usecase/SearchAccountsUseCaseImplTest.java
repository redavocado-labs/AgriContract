package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRowResponse;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.dto.SearchAccountsQuery;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.agricontract.user.domain.repository.UserProfileRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SearchAccountsUseCaseImplTest {

    private final UserProfileRepository users = mock(UserProfileRepository.class);
    private final SearchAccountsUseCase useCase = new SearchAccountsUseCaseImpl(users);

    @Test
    void emptyQueryWithRole_listsThatRole() {
        UserProfile inspector = UserProfile.createStaff(new UserId("i-1"), "Giam dinh Dak Lak", Role.INSPECTOR,
                "i@example.test", "admin-1", Instant.parse("2026-12-01T00:00:00Z"));
        when(users.search(null, Role.INSPECTOR, 1, 10))
                .thenReturn(new UserProfileRepository.PageSlice<>(List.of(inspector), 11));

        PageResult<AccountRowResponse> page = useCase.execute(new SearchAccountsQuery("", Role.INSPECTOR, 1, 10));

        assertThat(page.content()).containsExactly(new AccountRowResponse("i-1", "Giam dinh Dak Lak",
                Role.INSPECTOR, VerificationStatus.VERIFIED));
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(10);
        assertThat(page.totalElements()).isEqualTo(11);
    }

    @Test
    void missingQueryWithRole_listsThatRole() {
        when(users.search(null, Role.OPERATOR, 0, 20)).thenReturn(new UserProfileRepository.PageSlice<>(List.of(), 0));

        assertThat(useCase.execute(new SearchAccountsQuery(null, Role.OPERATOR, 0, 20)).content()).isEmpty();
    }

    @Test
    void queryIsTrimmed_andRoleIsOptional() {
        when(users.search("Ca phe", null, 0, 20)).thenReturn(new UserProfileRepository.PageSlice<>(List.of(), 0));

        useCase.execute(new SearchAccountsQuery("  Ca phe ", null, 0, 20));

        verify(users).search("Ca phe", null, 0, 20);
    }

    @Test
    void noQueryAndNoRole_isABadRequest() {
        assertThatThrownBy(() -> useCase.execute(new SearchAccountsQuery("  ", null, 0, 20)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(users, never()).search(anyString(), any(), anyInt(), anyInt());
    }

    @Test
    void oneCharacterQuery_isABadRequest() {
        assertThatThrownBy(() -> useCase.execute(new SearchAccountsQuery("C", Role.SELLER, 0, 20)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
