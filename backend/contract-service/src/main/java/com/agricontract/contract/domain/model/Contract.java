package com.agricontract.contract.domain.model;

import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import com.agricontract.contract.domain.model.consent.ConsentActionType;
import com.agricontract.contract.domain.model.consent.ConsentEvidence;
import com.agricontract.contract.domain.model.consent.ConsentStatement;
import com.agricontract.contract.domain.model.consent.ConsentStatements;
import com.agricontract.contract.domain.model.consent.ConsentSubjectType;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.signature.OtpChallenge;
import com.agricontract.contract.domain.model.signature.Signature;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.model.vo.ContractTerms;
import com.agricontract.contract.domain.model.vo.Money;
import com.agricontract.contract.domain.model.vo.Quantity;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.terms.ContractTermsSnapshot;
import com.agricontract.contract.domain.model.terms.InvalidContractTermsException;
import com.agricontract.contract.domain.model.terms.MilestoneTerm;
import lombok.AccessLevel;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// Aggregate Root
// State machine (Phase 2, milestone-escrow design §3.1): OFFERED → NEGOTIATING → SIGNED → ACTIVE → SETTLED.
// Phase 1 delivery/cancel/dispute paths are removed; Phase 2 termination and milestones replace them.
@Getter
public class Contract {
    public static final int MAX_OFFER_VALIDITY_DAYS = 5;

    private ContractId contractId;
    private String listingId;
    private String sellerId;
    private String buyerId;
    private String productName;       // snapshot at offer time
    private String buyerOrgName;      // snapshot at offer time
    private String sellerOrgName;     // snapshot at offer time
    private String buyerEmail;        // snapshot at offer time
    private String sellerEmail;       // snapshot at offer time
    private ContractTerms terms;
    /** Phase 2 coffee terms + signedContentHash; null only for Phase 1 rows created before #92. */
    private CanonicalTerms coffeeTerms;
    /**
     * Quantity product-service reserved for this contract at create (design §2.1d); null for rows created before
     * #232. Read through {@link #getReservedQuantity()}.
     */
    @Getter(AccessLevel.NONE)
    private BigDecimal reservedQuantity;
    private ContractStatus status;
    /**
     * D93: the final remedy decision whose cleared lock ends this contract, and the status it then takes. Both null
     * or both set; kept after the commit as evidence of the decision that closed the contract.
     */
    private String pendingTerminalDecisionId;
    private ContractStatus pendingTerminalStatus;
    /** When the contract became SETTLED (D93: escrow.contract_lock_cleared); null before. */
    private Instant settledAt;
    /** D128: on a replacement draft, the ACTIVE contract it supersedes once SIGNED; null on an ordinary contract. */
    private String replacesContractId;
    /** D128: on the old contract, its replacement; set from REPLACEMENT_PENDING on. */
    private String supersededByContractId;
    /** D139: Vietnam business days the offer stays open after its creation or last terms change (1 to 5). */
    private int offerValidityBusinessDays = MAX_OFFER_VALIDITY_DAYS;
    /** D139: when the unsigned offer is withdrawn by the system; null on a replacement draft (D128 has its own). */
    private Instant offerExpiresAt;
    /** #909: 1 at creation, plus one for every terms change. */
    private int termsVersion = 1;
    /** When the row was created and last written, as loaded; null for a contract not stored yet. */
    private Instant createdAt;
    private Instant updatedAt;
    /** Optimistic-lock version as loaded; null for a contract not stored yet. */
    private Long version;
    /** signedContentHash per party that has signed, loaded from the signature table (the only source). */
    @Getter(AccessLevel.NONE)
    private Map<SignerRole, String> signedHashes;

    private Contract() {
        this.signedHashes = new EnumMap<>(SignerRole.class);
    }

    public static Contract reconstitute(
            ContractId contractId, String listingId,
            String buyerId, String sellerId,
            String productName, String buyerOrgName, String sellerOrgName,
            String buyerEmail, String sellerEmail,
            ContractTerms terms, CanonicalTerms coffeeTerms, ContractStatus status,
            Map<SignerRole, String> signedHashes, Long version) {
        return reconstitute(contractId, listingId, buyerId, sellerId, productName, buyerOrgName, sellerOrgName,
                buyerEmail, sellerEmail, terms, coffeeTerms, status, signedHashes, version, null);
    }

    /** reservedQuantity: as stored at create (#232); null for rows created before it. */
    public static Contract reconstitute(
            ContractId contractId, String listingId,
            String buyerId, String sellerId,
            String productName, String buyerOrgName, String sellerOrgName,
            String buyerEmail, String sellerEmail,
            ContractTerms terms, CanonicalTerms coffeeTerms, ContractStatus status,
            Map<SignerRole, String> signedHashes, Long version, BigDecimal reservedQuantity) {
        Contract contract = new Contract();
        contract.coffeeTerms = coffeeTerms;
        contract.version = version;
        contract.reservedQuantity = reservedQuantity;

        contract.contractId = contractId;
        contract.listingId = listingId;
        contract.productName = productName;
        contract.buyerId = buyerId;
        contract.buyerOrgName = buyerOrgName;
        contract.buyerEmail = buyerEmail;
        contract.sellerId = sellerId;
        contract.sellerOrgName = sellerOrgName;
        contract.sellerEmail = sellerEmail;
        contract.terms = terms;
        contract.status = status;
        contract.signedHashes.putAll(signedHashes);

        return contract;
    }

    /** With the D93 terminal guard columns (#139), as stored. */
    public static Contract reconstitute(
            ContractId contractId, String listingId,
            String buyerId, String sellerId,
            String productName, String buyerOrgName, String sellerOrgName,
            String buyerEmail, String sellerEmail,
            ContractTerms terms, CanonicalTerms coffeeTerms, ContractStatus status,
            Map<SignerRole, String> signedHashes, Long version, BigDecimal reservedQuantity,
            String pendingTerminalDecisionId, ContractStatus pendingTerminalStatus, Instant settledAt) {
        if ((pendingTerminalDecisionId == null) != (pendingTerminalStatus == null)) {
            throw new IllegalStateException("Contract " + contractId.value()
                    + " has a pending terminal decision without its status, or the reverse");
        }
        Contract contract = reconstitute(contractId, listingId, buyerId, sellerId, productName, buyerOrgName,
                sellerOrgName, buyerEmail, sellerEmail, terms, coffeeTerms, status, signedHashes, version,
                reservedQuantity);
        contract.pendingTerminalDecisionId = pendingTerminalDecisionId;
        contract.pendingTerminalStatus = pendingTerminalStatus;
        contract.settledAt = settledAt;
        return contract;
    }

    /** D128 links, as stored; called by the persistence mapper right after reconstitute. */
    public Contract withReplacementLinks(String replacesContractId, String supersededByContractId) {
        this.replacesContractId = replacesContractId;
        this.supersededByContractId = supersededByContractId;
        return this;
    }

    /** D139 columns, as stored; called by the persistence mapper right after reconstitute. */
    public Contract withOfferValidity(int businessDays, Instant expiresAt) {
        this.offerValidityBusinessDays = businessDays;
        this.offerExpiresAt = expiresAt;
        return this;
    }

    /** D139: how long this offer stays open; set once at create, reused by every reset of the deadline. */
    public void chooseOfferValidity(int businessDays) {
        if (businessDays < 1 || businessDays > MAX_OFFER_VALIDITY_DAYS) {
            throw new InvalidContractTermsException("offerValidityBusinessDays must be 1 to "
                    + MAX_OFFER_VALIDITY_DAYS);
        }
        this.offerValidityBusinessDays = businessDays;
    }

    /** D139: the deadline counted from the creation or the last terms change; signing never moves it. */
    public void openOfferUntil(Instant expiresAt) {
        requireOpenOffer();
        this.offerExpiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    }

    /** D139: whether the offer still waits for a signature and its deadline has passed. */
    public boolean isOfferExpired(Instant now) {
        return (status == ContractStatus.OFFERED || status == ContractStatus.NEGOTIATING)
                && !isReplacementDraft() && offerExpiresAt != null && now.isAfter(offerExpiresAt);
    }

    /** D139: OFFERED/NEGOTIATING → WITHDRAWN by the system, the WITHDRAW_OFFER path; nothing was locked. */
    public void expireOffer(Instant now) {
        if (!isOfferExpired(now)) {
            throw new IllegalStateException("Offer " + this.contractId.value() + " is " + this.status
                    + " and expires at " + this.offerExpiresAt);
        }
        this.status = ContractStatus.WITHDRAWN;
    }

    private void requireOpenOffer() {
        if (isReplacementDraft() || (status != ContractStatus.OFFERED && status != ContractStatus.NEGOTIATING)) {
            throw new IllegalStateException("Contract " + this.contractId.value() + " is not an open offer");
        }
    }

    /** The row's own times, as stored; called by the persistence mapper right after reconstitute. */
    public Contract withRowTimes(Instant createdAt, Instant updatedAt) {
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        return this;
    }

    /** #909 terms version, as stored; called by the persistence mapper right after reconstitute. */
    public Contract withTermsVersion(int termsVersion) {
        this.termsVersion = termsVersion;
        return this;
    }

    /**
     * D128: a replacement draft of {@code replaced}, same parties and listing, the proposer's new terms. It is an
     * ordinary offer except that its terms are not negotiated: the other party confirms or lets it lapse.
     */
    public static Contract offerReplacement(ContractId contractId, Contract replaced, String buyerOrgName,
                                            String sellerOrgName, String buyerEmail, String sellerEmail,
                                            CanonicalTerms coffeeTerms) {
        Contract draft = offerCoffee(contractId, replaced.listingId, replaced.buyerId, replaced.sellerId,
                buyerOrgName, sellerOrgName, buyerEmail, sellerEmail, coffeeTerms);
        draft.replacesContractId = replaced.contractId.value();
        return draft;
    }

    /** D128: a draft that replaces another contract once SIGNED. */
    public boolean isReplacementDraft() {
        return replacesContractId != null;
    }

    public static Contract offer(ContractId contractId, String listingId,
                                 String buyerId, String sellerId,
                                 String productName, String buyerOrgName, String sellerOrgName,
                                 String buyerEmail, String sellerEmail,
                                 ContractTerms terms) {
        Contract contract = new Contract();
        contract.contractId = contractId;
        contract.listingId = listingId;
        contract.buyerId = buyerId;
        contract.sellerId = sellerId;
        contract.buyerOrgName = buyerOrgName;
        contract.sellerOrgName = sellerOrgName;
        contract.buyerEmail = buyerEmail;
        contract.sellerEmail = sellerEmail;
        contract.terms = terms;
        contract.status = ContractStatus.OFFERED;
        contract.productName = productName;

        return contract;
    }

    /**
     * Phase 2 offer with full coffee terms. The Phase 1 columns are kept filled as a read projection of the
     * signed terms until the Phase 1 flow is removed.
     */
    public static Contract offerCoffee(ContractId contractId, String listingId,
                                       String buyerId, String sellerId,
                                       String buyerOrgName, String sellerOrgName,
                                       String buyerEmail, String sellerEmail,
                                       CanonicalTerms coffeeTerms) {
        ContractTermsSnapshot snapshot = coffeeTerms.snapshot();
        Contract contract = offer(contractId, listingId, buyerId, sellerId,
                snapshot.goodsTerms().productName(), buyerOrgName, sellerOrgName, buyerEmail, sellerEmail,
                legacyProjection(snapshot));
        contract.coffeeTerms = coffeeTerms;
        // The caller reserved exactly Σ committedQuantity at product-service before this offer (design §2.1d).
        contract.reservedQuantity = snapshot.totalQuantity();
        return contract;
    }

    /**
     * kg reserved at product-service for this contract. A coffee row created before #232 has no stored value; its
     * reservation equals the terms' total, which PATCH keeps unchanged (F18). Null for a Phase 1 row.
     */
    public BigDecimal getReservedQuantity() {
        if (reservedQuantity != null) {
            return reservedQuantity;
        }
        return coffeeTerms == null ? null : coffeeTerms.snapshot().totalQuantity();
    }

    /** As persisted: null until #232 stored it, so an old row is never back-filled by a save. */
    public BigDecimal getStoredReservedQuantity() {
        return reservedQuantity;
    }

    /**
     * PATCH terms (#93). Either party may revise while OFFERED/NEGOTIATING, until the first valid signature.
     * The total kg must stay equal to what product-service reserved for this contract (F18): changing the total
     * means withdrawing and making a new offer. goodsTerms come from the stored snapshot, never from the caller.
     */
    public void reviseCoffeeTerms(String userId, CanonicalTerms revised) {
        //Guard
        if (!userId.equals(sellerId) && !userId.equals(buyerId)) {
            throw new UnauthorizedContractAccessException("This user doesn't have right to access.");
        }
        if (this.coffeeTerms == null) {
            throw new ContractConflictException(ContractConflictException.LEGACY_TERMS,
                    "This contract has no coffee terms; create a new offer instead.");
        }
        if (isReplacementDraft()) {
            throw new ContractConflictException(ContractConflictException.NOT_NEGOTIABLE,
                    "A replacement draft is not negotiated; propose a new replacement to change its terms.");
        }
        if (this.status != ContractStatus.OFFERED && this.status != ContractStatus.NEGOTIATING) {
            throw new ContractConflictException(ContractConflictException.NOT_NEGOTIABLE,
                    "Terms can only change while the contract is OFFERED or NEGOTIATING, not " + this.status + ".");
        }
        if (!this.signedHashes.isEmpty()) {
            throw new ContractConflictException(ContractConflictException.TERMS_FROZEN,
                    "Terms are frozen after the first signature.");
        }
        ContractTermsSnapshot current = this.coffeeTerms.snapshot();
        if (!revised.snapshot().goodsTerms().equals(current.goodsTerms())) {
            throw new InvalidContractTermsException("goodsTerms are fixed at offer time and cannot be revised");
        }
        BigDecimal reserved = getReservedQuantity();
        if (revised.snapshot().totalQuantity().compareTo(reserved) != 0) {
            throw new InvalidContractTermsException("Total committed quantity must stay "
                    + reserved.stripTrailingZeros().toPlainString()
                    + " kg, the quantity reserved for this offer; withdraw and make a new offer to change it");
        }
        //Mutate
        this.coffeeTerms = revised;
        this.termsVersion++;
        this.terms = legacyProjection(revised.snapshot());
        this.status = ContractStatus.NEGOTIATING;
    }

    /**
     * Checkbox consent before an OTP challenge (#94). Refuses, without any side effect, when the caller is not
     * the party it claims to be, the contract can no longer be signed or already carries this party's signature,
     * the statement version is not the one in force, or the caller is looking at other terms than the current
     * ones. Returns the evidence to append in the same transaction as the OTP challenge.
     */
    /**
     * D42: a party ticks the CANCEL_ACTIVATION statement while looking at the signed terms. Only for a SIGNED coffee
     * contract; whether its deposit lock failed is the caller's check (activation recovery lives outside the aggregate).
     */
    public ConsentEvidence consentToCancelActivation(String userId, SignerRole claimedRole,
                                                     String presentedStatementVersion, String presentedContentHash,
                                                     ConsentStatements statements, UUID consentId,
                                                     Instant consentedAt, String correlationId) {
        String partyId = claimedRole == SignerRole.BUYER ? buyerId : sellerId;
        if (!userId.equals(partyId)) {
            throw new UnauthorizedContractAccessException("This user is not the " + claimedRole + " of this contract.");
        }
        if (this.coffeeTerms == null || this.status != ContractStatus.SIGNED) {
            throw new ContractConflictException(ContractConflictException.NOT_CANCELLABLE,
                    "Only a SIGNED contract waiting for its deposits can be cancelled, not " + this.status + ".");
        }
        ConsentStatement statement = statements.requireActiveCancelActivation(claimedRole, presentedStatementVersion);
        if (!this.coffeeTerms.signedContentHash().equals(presentedContentHash)) {
            throw new ContractConflictException(ContractConflictException.PRESENTED_CONTENT_STALE,
                    "The fingerprint shown is not this contract's; reload the page.");
        }
        return new ConsentEvidence(consentId, ConsentActionType.CANCEL_ACTIVATION, ConsentSubjectType.CONTRACT,
                this.contractId.value(), userId, claimedRole, statement.statementCode(),
                statement.statementVersion(), statement.statementHash(), presentedContentHash, consentedAt,
                correlationId);
    }

    public ConsentEvidence consentToSign(String userId, SignerRole claimedRole, String presentedStatementVersion,
                                         String presentedContentHash, ConsentStatements statements,
                                         UUID consentId, Instant consentedAt, String correlationId) {
        //Guard
        String partyId = claimedRole == SignerRole.BUYER ? buyerId : sellerId;
        if (!userId.equals(partyId)) {
            throw new UnauthorizedContractAccessException("This user is not the " + claimedRole + " of this contract.");
        }
        if (this.coffeeTerms == null) {
            throw new ContractConflictException(ContractConflictException.LEGACY_TERMS,
                    "This contract has no coffee terms; create a new offer instead.");
        }
        if (this.status != ContractStatus.OFFERED && this.status != ContractStatus.NEGOTIATING) {
            throw new ContractConflictException(ContractConflictException.NOT_SIGNABLE,
                    "Only an OFFERED or NEGOTIATING contract can be signed, not " + this.status + ".");
        }
        if (this.signedHashes.containsKey(claimedRole)) {
            throw new ContractConflictException(ContractConflictException.ALREADY_SIGNED,
                    "This party has already signed.");
        }
        ConsentStatement statement = statements.requireActiveSignContract(claimedRole, presentedStatementVersion);
        if (!this.coffeeTerms.signedContentHash().equals(presentedContentHash)) {
            throw new ContractConflictException(ContractConflictException.PRESENTED_CONTENT_STALE,
                    "The terms changed since this page was loaded; reload and review them before signing.");
        }
        //Record
        return new ConsentEvidence(consentId, ConsentActionType.SIGN_CONTRACT, ConsentSubjectType.CONTRACT,
                this.contractId.value(), userId, claimedRole, statement.statementCode(),
                statement.statementVersion(), statement.statementHash(), presentedContentHash, consentedAt,
                correlationId);
    }

    private static ContractTerms legacyProjection(ContractTermsSnapshot snapshot) {
        var negotiated = snapshot.negotiated();
        var lastDelivery = negotiated.milestoneSchedule().stream()
                .map(MilestoneTerm::expectedDeliveryDate)
                .max(Comparator.naturalOrder())
                .orElseThrow();
        return new ContractTerms(
                new Quantity(snapshot.totalQuantity(), "KG"),
                new Money(negotiated.agreedPrice().value(), negotiated.currency()),
                lastDelivery,
                negotiated.buyerPenaltyRate(),
                negotiated.sellerDepositRate(),
                null);
    }

    /** The party this user is on this contract, empty for anyone else. */
    public Optional<SignerRole> roleOf(String userId) {
        if (userId.equals(buyerId)) {
            return Optional.of(SignerRole.BUYER);
        }
        if (userId.equals(sellerId)) {
            return Optional.of(SignerRole.SELLER);
        }
        return Optional.empty();
    }

    /**
     * Records one party's signature once its OTP is verified (#97, signature design §6 steps 4-5). The challenge
     * must be for these exact terms; the second signature must be on the same hash as the first, and then the
     * contract becomes SIGNED. Throws, without any change, when the contract can no longer be signed.
     */
    public Signature sign(String userId, OtpChallenge verified, Instant authTime, Instant signedAt,
                          String ipAddress, UUID signatureId) {
        //Guard
        SignerRole role = verified.signerRole();
        String partyId = role == SignerRole.BUYER ? buyerId : sellerId;
        if (!userId.equals(partyId) || !userId.equals(verified.userId())) {
            throw new UnauthorizedContractAccessException("This user is not the " + role + " of this contract.");
        }
        if (!verified.contractId().equals(this.contractId.value())) {
            throw new IllegalStateException("Challenge " + verified.otpId() + " is not for contract "
                    + this.contractId.value());
        }
        if (this.coffeeTerms == null) {
            throw new ContractConflictException(ContractConflictException.LEGACY_TERMS,
                    "This contract has no coffee terms; create a new offer instead.");
        }
        if (this.status != ContractStatus.OFFERED && this.status != ContractStatus.NEGOTIATING) {
            throw new ContractConflictException(ContractConflictException.NOT_SIGNABLE,
                    "Only an OFFERED or NEGOTIATING contract can be signed, not " + this.status + ".");
        }
        if (this.signedHashes.containsKey(role)) {
            throw new ContractConflictException(ContractConflictException.ALREADY_SIGNED,
                    "This party has already signed.");
        }
        String hash = this.coffeeTerms.signedContentHash();
        if (!hash.equals(verified.signedContentHash())) {
            throw new ContractConflictException(ContractConflictException.TERMS_CHANGED_SINCE_CODE,
                    "The terms changed after this code was sent; start signing again.");
        }
        String otherHash = this.signedHashes.get(role == SignerRole.BUYER ? SignerRole.SELLER : SignerRole.BUYER);
        if (otherHash != null && !otherHash.equals(hash)) {
            throw new IllegalStateException("Contract " + this.contractId.value()
                    + " has a signature on other terms than the current ones");
        }
        // F18 (design §2.1d): the second signature binds only the quantity product-service reserved for this offer.
        if (otherHash != null
                && this.coffeeTerms.snapshot().totalQuantity().compareTo(getReservedQuantity()) != 0) {
            throw new ContractConflictException(ContractConflictException.RESERVED_QUANTITY_MISMATCH,
                    "The terms total no longer matches the quantity reserved for this offer; it cannot be signed.");
        }
        //Mutate
        this.signedHashes.put(role, hash);
        if (this.signedHashes.size() == 2) {
            this.status = ContractStatus.SIGNED;
        }
        return new Signature(signatureId, this.contractId.value(), role, userId, verified.otpId(),
                verified.consentId(), authTime, signedAt, hash, ipAddress);
    }

    /**
     * WITHDRAW_OFFER (#233, milestone-escrow design §6.1): either party ends the offer before the second signature,
     * the party that already signed included (one signature binds no one). OFFERED/NEGOTIATING → WITHDRAWN,
     * terminal. No money moves: nothing is locked before SIGNED. Returns the party that withdrew; the caller writes
     * contract.withdrawn and contract.terminated(WITHDRAW_OFFER) in the same transaction, under the row lock that
     * also serialises it with a concurrent second signature.
     */
    public SignerRole withdraw(String userId) {
        //Guard
        SignerRole role = roleOf(userId).orElseThrow(() ->
                new UnauthorizedContractAccessException("This user is not a party of this contract."));
        if (this.coffeeTerms == null) {
            throw new ContractConflictException(ContractConflictException.LEGACY_TERMS,
                    "This contract has no coffee terms and cannot be withdrawn this way.");
        }
        if (this.status != ContractStatus.OFFERED && this.status != ContractStatus.NEGOTIATING) {
            throw new ContractConflictException(ContractConflictException.NOT_WITHDRAWABLE,
                    "Only an offer not yet signed by both parties can be withdrawn; this contract is "
                            + this.status + ".");
        }
        //Mutate
        this.status = ContractStatus.WITHDRAWN;
        return role;
    }

    /**
     * D128: the replacement draft's proposal lapsed before the second signature. OFFERED/NEGOTIATING → WITHDRAWN, like
     * a withdraw by the system; nothing was locked.
     */
    public void expireReplacementDraft() {
        if (!isReplacementDraft()) {
            throw new IllegalStateException("Contract " + this.contractId.value() + " is not a replacement draft");
        }
        if (this.status != ContractStatus.OFFERED && this.status != ContractStatus.NEGOTIATING) {
            throw new ContractConflictException(ContractConflictException.NOT_WITHDRAWABLE,
                    "Only an unsigned replacement draft lapses; this one is " + this.status + ".");
        }
        this.status = ContractStatus.WITHDRAWN;
    }

    /** Parties that have signed, BUYER and/or SELLER. */
    public Set<SignerRole> getSignedRoles() {
        return Set.copyOf(signedHashes.keySet());
    }

    /**
     * SIGNED → ACTIVE once every required deposit is locked (escrow.deposit_locked, #103, D40). Signing is not
     * activation: only this moves the contract to the money milestone. contract.activated is written by the
     * caller to the event outbox in the same transaction.
     */
    public void activate() {
        //Guard
        if (this.status != ContractStatus.SIGNED) {
            throw new ContractConflictException(ContractConflictException.NOT_ACTIVATABLE,
                    "Only a SIGNED contract can be activated, not " + this.status + ".");
        }
        //Mutate
        this.status = ContractStatus.ACTIVE;
    }

    /**
     * SIGNED → ACTIVATION_REFUND_PENDING (D42): the parties' cancel conditions hold. contract.activation_refund_requested
     * is written by the caller in the same transaction; escrow returns the locked deposits.
     */
    public void startActivationRefund() {
        if (this.status != ContractStatus.SIGNED) {
            throw new ContractConflictException(ContractConflictException.NOT_CANCELLABLE,
                    "Only a SIGNED contract waiting for its deposits can be cancelled, not " + this.status + ".");
        }
        this.status = ContractStatus.ACTIVATION_REFUND_PENDING;
    }

    /** ACTIVATION_REFUND_PENDING → ACTIVATION_FAILED once escrow confirmed every return (lock = 0). Terminal. */
    public void failActivation() {
        if (this.status != ContractStatus.ACTIVATION_REFUND_PENDING) {
            throw new ContractConflictException(ContractConflictException.NOT_CANCELLABLE,
                    "Activation can only fail after the refund started, not in " + this.status + ".");
        }
        this.status = ContractStatus.ACTIVATION_FAILED;
    }

    /**
     * D93: the final remedy decision is made; the contract stays ACTIVE until escrow confirms that every leg of it
     * completed and the contract lock is 0.00 ({@link #commitTerminal}). SETTLED (normal completion, #238) or
     * TERMINATED (a termination decision, D105). The same decision again is a no-op; another decision while one is
     * pending is a bug of the caller.
     */
    public void awaitTerminal(String remedyDecisionId, ContractStatus target) {
        Objects.requireNonNull(remedyDecisionId, "remedyDecisionId");
        if (target != ContractStatus.SETTLED && target != ContractStatus.TERMINATED) {
            throw new IllegalArgumentException("Only SETTLED or TERMINATED can wait for a cleared lock, not " + target);
        }
        if (remedyDecisionId.equalsIgnoreCase(this.pendingTerminalDecisionId) && target == this.pendingTerminalStatus) {
            return;
        }
        if (this.status != ContractStatus.ACTIVE) {
            throw new IllegalStateException("Contract " + this.contractId.value() + " is " + this.status
                    + "; only an ACTIVE contract waits for a terminal decision");
        }
        if (this.pendingTerminalDecisionId != null) {
            throw new IllegalStateException("Contract " + this.contractId.value() + " already waits for decision "
                    + this.pendingTerminalDecisionId + " (" + this.pendingTerminalStatus + "), not "
                    + remedyDecisionId + " (" + target + ")");
        }
        this.pendingTerminalDecisionId = remedyDecisionId.toLowerCase(Locale.ROOT);
        this.pendingTerminalStatus = target;
    }

    /**
     * D93, escrow.contract_lock_cleared: commits the pending terminal status when its decision is among the cleared
     * ones (a list, since an earlier penalty leg may complete after the final deposit return). Anything else leaves
     * the contract unchanged. The pending columns are kept as evidence.
     */
    public TerminalCommitResult commitTerminal(Collection<String> clearedDecisionIds, Instant now) {
        Objects.requireNonNull(clearedDecisionIds, "clearedDecisionIds");
        Objects.requireNonNull(now, "now");
        boolean superseding = this.status == ContractStatus.SUPERSEDE_REFUND_PENDING
                && this.pendingTerminalStatus == ContractStatus.SUPERSEDED;
        if (this.status != ContractStatus.ACTIVE && !superseding) {
            return TerminalCommitResult.NOT_ACTIVE;
        }
        if (this.pendingTerminalDecisionId == null) {
            return TerminalCommitResult.NOTHING_PENDING;
        }
        if (clearedDecisionIds.stream().noneMatch(this.pendingTerminalDecisionId::equalsIgnoreCase)) {
            return TerminalCommitResult.PENDING_NOT_CLEARED;
        }
        this.status = this.pendingTerminalStatus;
        this.settledAt = now;
        return TerminalCommitResult.COMMITTED;
    }

    /**
     * D128 commit point: the replacement draft just reached SIGNED, so this ACTIVE contract stops operating
     * (ACTIVE → REPLACEMENT_PENDING) and remembers its replacement. The caller then issues the refund
     * ({@link #awaitSupersedeRefund}) in the same transaction.
     */
    public void beginReplacement(String replacementContractId) {
        Objects.requireNonNull(replacementContractId, "replacementContractId");
        if (this.status != ContractStatus.ACTIVE || this.pendingTerminalDecisionId != null) {
            throw new ContractConflictException(ContractConflictException.NOT_TERMINABLE,
                    "The contract to replace is " + this.status
                            + (this.pendingTerminalDecisionId == null ? "" : " and ending") + "; it must be ACTIVE.");
        }
        this.status = ContractStatus.REPLACEMENT_PENDING;
        this.supersededByContractId = replacementContractId;
    }

    /**
     * D128: the no-fault refund of every lock is issued (REPLACEMENT_PENDING → SUPERSEDE_REFUND_PENDING); SUPERSEDED
     * comes only once escrow.contract_lock_cleared names {@code remedyDecisionId} ({@link #commitTerminal}).
     */
    public void awaitSupersedeRefund(String remedyDecisionId) {
        Objects.requireNonNull(remedyDecisionId, "remedyDecisionId");
        if (this.status != ContractStatus.REPLACEMENT_PENDING) {
            throw new IllegalStateException("Contract " + this.contractId.value() + " is " + this.status
                    + "; only a REPLACEMENT_PENDING contract waits for its supersede refund");
        }
        this.status = ContractStatus.SUPERSEDE_REFUND_PENDING;
        this.pendingTerminalDecisionId = remedyDecisionId.toLowerCase(Locale.ROOT);
        this.pendingTerminalStatus = ContractStatus.SUPERSEDED;
    }
}
