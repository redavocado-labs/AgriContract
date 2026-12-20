package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRowResponse;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.dto.SearchAccountsQuery;

public interface SearchAccountsUseCase {
    PageResult<AccountRowResponse> execute(SearchAccountsQuery query);
}
