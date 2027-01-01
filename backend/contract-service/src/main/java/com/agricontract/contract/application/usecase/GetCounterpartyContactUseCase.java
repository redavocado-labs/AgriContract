package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.ContractReadViews.CounterpartyContact;
import com.agricontract.contract.application.port.CounterpartyContactPort;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.ContractReadAccess;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ContactAccessLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;

/**
 * getCounterpartyContact (D186): the other party's phone and address, to arrange delivery. Only the two parties and
 * only while the contract is ACTIVE. user-service is asked outside any transaction; the read is then logged, and only
 * once the log row is committed does the caller get the answer. Nothing of it is stored or written to the log.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GetCounterpartyContactUseCase {
    private final ContractReadAccess access;
    private final CounterpartyContactPort contacts;
    private final ContactAccessLogRepository accessLog;
    private final TransactionRunner transactions;
    private final Clock clock;

    public CounterpartyContact execute(String contractId, String actorId, Set<String> roles) {
        Contract contract = transactions.inTransaction(() -> access.require(contractId, actorId, roles, Set.of()));
        if (contract.getStatus() != ContractStatus.ACTIVE) {
            throw new ContractConflictException(ContractConflictException.NOT_ACTIVE,
                    "The other party's contact is shown only while the contract is ACTIVE; it is "
                            + contract.getStatus() + ".");
        }
        boolean buyerAsks = contract.roleOf(actorId).orElseThrow() == SignerRole.BUYER;
        String otherParty = buyerAsks ? contract.getSellerId() : contract.getBuyerId();
        CounterpartyContact found = contacts.find(otherParty);

        transactions.inTransaction(() -> accessLog.append(contractId, actorId, otherParty,
                Instant.now(clock).truncatedTo(ChronoUnit.MICROS)));
        log.info("event=counterparty_contact_read contractId={} readerRole={}", contractId,
                buyerAsks ? SignerRole.BUYER : SignerRole.SELLER);
        String name = found.organizationName() != null ? found.organizationName()
                : buyerAsks ? contract.getSellerOrgName() : contract.getBuyerOrgName();
        return new CounterpartyContact(name, blankToNull(found.phone()), blankToNull(found.address()));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
