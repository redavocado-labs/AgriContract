package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.SearchAccountsQuery;
import com.agricontract.user.application.usecase.SearchAccountsUseCase;
import com.agricontract.user.infrastructure.web.dto.AccountPageResponse;
import com.agricontract.user.infrastructure.web.dto.RoleParam;
import com.agricontract.user.infrastructure.web.dto.SearchAccountsRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// searchAccounts: ADMIN, OPERATOR, ARBITRATOR (SecurityConfig, contract x-roles).
@RestController
@RequestMapping("/api/v1/admin/accounts")
@RequiredArgsConstructor
public class AdminAccountController {
    private final SearchAccountsUseCase searchAccountsUseCase;

    @GetMapping
    public AccountPageResponse search(@ModelAttribute @Valid SearchAccountsRequest request) {
        return AccountPageResponse.from(searchAccountsUseCase.execute(
                new SearchAccountsQuery(request.getQ(), RoleParam.toDomain(request.getRole()),
                        request.getPage(), request.getSize())));
    }
}
