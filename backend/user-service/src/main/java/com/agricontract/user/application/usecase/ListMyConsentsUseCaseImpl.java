package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ConsentRecordResponse;
import com.agricontract.user.application.dto.ConsentStateResponse;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.domain.model.vo.ConsentCode;
import com.agricontract.user.domain.repository.ConsentRecordRepository;
import com.agricontract.user.domain.repository.ConsentRecordRepository.Visible;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** listMyConsents and listMyConsentHistory (design §12): the caller's own consents and their organization's. */
@Service
@RequiredArgsConstructor
public class ListMyConsentsUseCaseImpl implements ListMyConsentsUseCase {

    private final ConsentRecordRepository consents;
    private final OrganizationMembershipRepository memberships;
    private final TransactionRunner transactions;

    @Override
    public List<ConsentStateResponse> current(String userId, ConsentCode code, String scopeId) {
        return consents.findCurrent(visible(userId, code, scopeId)).stream().map(ConsentStateResponse::from).toList();
    }

    @Override
    public PageResult<ConsentRecordResponse> history(String userId, ConsentCode code, String scopeId, int page,
                                                     int size) {
        return transactions.inTransaction(() -> {
            Visible visible = visible(userId, code, scopeId);
            return new PageResult<>(consents.findHistory(visible, page, size).stream()
                    .map(ConsentRecordResponse::from).toList(), page, size, consents.countHistory(visible));
        });
    }

    private Visible visible(String userId, ConsentCode code, String scopeId) {
        return new Visible(userId, memberships.organizationIdOf(userId).orElse(null), code, scopeId);
    }
}
