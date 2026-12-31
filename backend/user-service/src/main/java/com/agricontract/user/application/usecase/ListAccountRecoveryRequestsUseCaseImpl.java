package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRecoveryRequestResponse;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.domain.model.AccountRecoveryRequest;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
import com.agricontract.user.domain.repository.AccountRecoveryRequestRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

// listAccountRecoveryRequests: the OPERATOR queue, oldest first.
@Service
@RequiredArgsConstructor
public class ListAccountRecoveryRequestsUseCaseImpl implements ListAccountRecoveryRequestsUseCase {

    private final AccountRecoveryRequestRepository requests;

    @Override
    public PageResult<AccountRecoveryRequestResponse> execute(AccountRecoveryStatus status, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page must be >= 0 and size between 1 and 100");
        }
        UserProfileRepository.PageSlice<AccountRecoveryRequest> slice = requests.page(status, page, size);
        return new PageResult<>(slice.content().stream().map(AccountRecoveryRequestResponse::from).toList(), page,
                size, slice.totalElements());
    }
}
