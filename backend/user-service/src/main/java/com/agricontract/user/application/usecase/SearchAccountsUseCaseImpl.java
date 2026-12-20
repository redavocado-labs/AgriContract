package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRowResponse;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.dto.SearchAccountsQuery;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * searchAccounts: staff look accounts up by organisation name, so no screen asks for a UUID. q may be empty only
 * when role is given, which is the staff list by role (D141). Rows carry no contact data. One query plus its count,
 * no transaction.
 */
@Service
@RequiredArgsConstructor
public class SearchAccountsUseCaseImpl implements SearchAccountsUseCase {
    static final int MIN_QUERY_LENGTH = 2;

    private final UserProfileRepository users;

    @Override
    public PageResult<AccountRowResponse> execute(SearchAccountsQuery query) {
        String q = query.q() == null || query.q().isBlank() ? null : query.q().trim();
        if (q == null && query.role() == null) {
            throw new IllegalArgumentException("q is required unless role is given");
        }
        if (q != null && q.length() < MIN_QUERY_LENGTH) {
            throw new IllegalArgumentException("q must have at least " + MIN_QUERY_LENGTH + " characters");
        }
        UserProfileRepository.PageSlice<UserProfile> found = users.search(q, query.role(), query.page(), query.size());
        return new PageResult<>(found.content().stream().map(AccountRowResponse::from).toList(), query.page(),
                query.size(), found.totalElements());
    }
}
