package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.CoffeeContractView;
import com.agricontract.contract.application.dto.ContractDetail;
import com.agricontract.contract.application.dto.ContractResponse;
import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.application.exception.ListingNotFoundException;
import com.agricontract.contract.application.exception.UnauthorizedContractActionException;
import com.agricontract.contract.application.port.ListingPort;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.ContractViews;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.repository.ContractRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class GetContractUseCase {
    /** The listing states that take an offer (product design §8b). */
    private static final Set<String> TAKES_OFFERS = Set.of("AVAILABLE", "PARTIALLY_COMMITTED");

    private final ContractRepository contractRepository;
    private final ContractViews views;
    private final ListingPort listings;
    private final TransactionRunner transactions;

    /**
     * The parties read their own contract; ADMIN reads any (getContract x-roles). That is a read only, not a fallback:
     * ADMIN still cannot act for OPERATOR or ARBITRATOR ({@code ContractAction}).
     */
    public ContractDetail execute(String contractId, String requesterId, Set<String> roles) {
        ContractDetail detail = transactions.inTransaction(() -> read(contractId, requesterId, roles));
        // "Offer again" is only for the buyer of a contract that ended; asked outside the transaction.
        if (!detail.isCoffee() || !ContractViews.ended(detail.coffee().status())
                || !requesterId.equals(detail.coffee().buyerId())) {
            return detail;
        }
        CoffeeContractView view = detail.coffee();
        return new ContractDetail(view.withOverview(view.overview().withListingAvailable(
                takesOffers(view.contractId(), view.listingId()))), null);
    }

    private ContractDetail read(String contractId, String requesterId, Set<String> roles) {
        Contract contract = contractRepository.findById(new ContractId(contractId))
                .orElseThrow(() -> new ContractNotFoundException(contractId));
        if (!roles.contains("ADMIN") && contract.roleOf(requesterId).isEmpty()) {
            throw new UnauthorizedContractActionException("Access denied");
        }
        return contract.getCoffeeTerms() == null ? new ContractDetail(null, ContractResponse.from(contract))
                : new ContractDetail(views.of(contract, requesterId), null);
    }

    /** Null when product-service did not answer: the contract is still readable, the button just stays away. */
    private Boolean takesOffers(String contractId, String listingId) {
        try {
            return TAKES_OFFERS.contains(listings.getListing(listingId).status());
        } catch (ListingNotFoundException gone) {
            return false;
        } catch (RuntimeException unavailable) {
            log.warn("event=listing_state_unknown contractId={} listingId={} reason={}", contractId, listingId,
                    unavailable.getMessage());
            return null;
        }
    }
}
