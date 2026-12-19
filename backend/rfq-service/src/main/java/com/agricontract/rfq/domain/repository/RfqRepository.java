package com.agricontract.rfq.domain.repository;

import com.agricontract.rfq.domain.model.CoffeeType;
import com.agricontract.rfq.domain.model.Rfq;
import com.agricontract.rfq.domain.model.RfqStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** RFQ persistence. Every write runs in the caller's transaction; rfq_version keeps the content of each version. */
public interface RfqRepository {

    Optional<Rfq> findById(UUID rfqId);

    /** Same as findById, holding a row lock until the transaction ends. */
    Optional<Rfq> lockById(UUID rfqId);

    void insert(Rfq rfq);

    /** Writes the current state; when {@code newVersion} the current terms are stored as a new rfq_version row. */
    void update(Rfq rfq, boolean newVersion);

    void delete(UUID rfqId);

    /** Serialises the "20 OPEN per organization" check of concurrent publishes for one organization. */
    void lockOrganization(UUID organizationId);

    int countOpen(UUID organizationId);

    List<Rfq> findByOrganization(UUID organizationId, RfqStatus status, int page, int size);

    long countByOrganization(UUID organizationId, RfqStatus status);

    List<UUID> findOpenIds(CoffeeType coffeeType);

    List<UUID> findExpiredOpenIds(Instant now, int limit);
}
