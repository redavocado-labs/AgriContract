package com.agricontract.rfq.application.port;

import com.agricontract.rfq.application.dto.SellerReputation;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * reputation-service getPublicReputationSummaries by organization (D132). Returns one entry per requested
 * organization or throws DependencyUnavailableException: the lock is a hard filter, so a partial answer is no answer.
 */
public interface SellerReputationPort {
    Map<UUID, SellerReputation> lookup(Set<UUID> sellerOrganizationIds);
}
