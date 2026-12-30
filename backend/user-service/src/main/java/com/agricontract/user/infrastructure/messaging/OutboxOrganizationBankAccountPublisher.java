package com.agricontract.user.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.user.application.port.OrganizationBankAccountPublisher;
import com.agricontract.user.domain.model.Organization;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// user.organization_bank_account_set (golden-flow-events.yaml, D142), aggregate = the organization. bank-service needs
// the whole account number, so this payload is never logged.
@Component
@RequiredArgsConstructor
public class OutboxOrganizationBankAccountPublisher implements OrganizationBankAccountPublisher {

    public static final String EVENT_TYPE = "user.organization_bank_account_set";
    static final String PRODUCER = "user-service";

    private final OutboxWriter outbox;

    @Override
    public void bankAccountSet(Organization organization, Instant setAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("organizationId", organization.getOrganizationId());
        payload.put("bankCode", organization.getBankCode());
        payload.put("accountNumber", organization.getBankAccountNumber());
        payload.put("accountHolderName", organization.getBankAccountHolderName());
        payload.put("setAt", setAt.toString());
        UUID eventId = UUID.randomUUID();
        outbox.append(new EventEnvelope(eventId, EVENT_TYPE, 1, setAt, PRODUCER, organization.getOrganizationId(),
                eventId.toString(), null, null, payload));
    }
}
