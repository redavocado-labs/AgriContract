package com.agricontract.contract.infrastructure.persistence.mapper;

import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.terms.TermsCanonicalizer;
import com.agricontract.contract.domain.model.vo.*;
import com.agricontract.contract.infrastructure.persistence.entity.ContractJpaEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
@RequiredArgsConstructor
public class ContractMapper {

    private final TermsCanonicalizer termsCanonicalizer;

    public ContractJpaEntity toJpaEntity(Contract contract) {
        ContractTerms terms = contract.getTerms();
        CanonicalTerms coffeeTerms = contract.getCoffeeTerms();
        return ContractJpaEntity.builder()
                .contractId(contract.getContractId().value())
                .listingId(contract.getListingId())
                .sellerId(contract.getSellerId())
                .buyerId(contract.getBuyerId())
                .productName(contract.getProductName())
                .buyerOrgName(contract.getBuyerOrgName())
                .sellerOrgName(contract.getSellerOrgName())
                .buyerEmail(contract.getBuyerEmail())
                .sellerEmail(contract.getSellerEmail())
                .quantity(terms.quantity().value())
                .quantityUnit(terms.quantity().unit())
                .agreedPrice(terms.agreedPrice().amount())
                .currency(terms.agreedPrice().currency())
                .deliveryDeadline(terms.deliveryDeadline())
                .buyerPenaltyRate(terms.buyerPenaltyRate())
                .sellerDepositRate(terms.sellerDepositRate())
                .qualitySpec(terms.qualitySpec())
                .termsSnapshot(coffeeTerms == null ? null : coffeeTerms.canonicalJson())
                .signedContentHash(coffeeTerms == null ? null : coffeeTerms.signedContentHash())
                .reservedQuantity(contract.getStoredReservedQuantity())
                .status(contract.getStatus())
                .pendingTerminalDecisionId(contract.getPendingTerminalDecisionId())
                .pendingTerminalStatus(contract.getPendingTerminalStatus())
                .settledAt(contract.getSettledAt())
                .offerValidityBusinessDays(contract.getOfferValidityBusinessDays())
                .offerExpiresAt(contract.getOfferExpiresAt())
                .termsVersion(contract.getTermsVersion())
                .replacesContractId(contract.getReplacesContractId())
                .supersededByContractId(contract.getSupersededByContractId())
                .build();
    }

    /** signedHashes: from the signature table, the only record of who signed. */
    public Contract toDomain(ContractJpaEntity e, Map<SignerRole, String> signedHashes) {
        ContractTerms terms = new ContractTerms(
                new Quantity(e.getQuantity(), e.getQuantityUnit()),
                new Money(e.getAgreedPrice(), e.getCurrency()),
                e.getDeliveryDeadline(),
                e.getBuyerPenaltyRate(),
                e.getSellerDepositRate(),
                e.getQualitySpec()
        );
        return Contract.reconstitute(
                new ContractId(e.getContractId()),
                e.getListingId(),
                e.getBuyerId(),
                e.getSellerId(),
                e.getProductName(),
                e.getBuyerOrgName(),
                e.getSellerOrgName(),
                e.getBuyerEmail(),
                e.getSellerEmail(),
                terms,
                e.getTermsSnapshot() == null ? null
                        : CanonicalTerms.restore(e.getTermsSnapshot(), e.getSignedContentHash(), termsCanonicalizer),
                e.getStatus(),
                signedHashes,
                e.getVersion(),
                e.getReservedQuantity(),
                e.getPendingTerminalDecisionId(),
                e.getPendingTerminalStatus(),
                e.getSettledAt()
        ).withReplacementLinks(e.getReplacesContractId(), e.getSupersededByContractId())
                .withOfferValidity(e.getOfferValidityBusinessDays(), e.getOfferExpiresAt())
                .withTermsVersion(e.getTermsVersion())
                .withRowTimes(instant(e.getCreatedAt()), instant(e.getUpdatedAt()));
    }

    /** @CreationTimestamp and @UpdateTimestamp write in the JVM's zone. */
    private static java.time.Instant instant(java.time.LocalDateTime written) {
        return written == null ? null : written.atZone(java.time.ZoneId.systemDefault()).toInstant();
    }
}
