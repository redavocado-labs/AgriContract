# Enum Ownership

Only the owning service defines and persists a business enum. Consumers use the serialized contract value and must not create a competing state machine or infer values from another field.

| Enum / value family | Owner | Canonical values / source |
|---|---|---|
| Application roles | user-service / Keycloak | `BUYER`, `SELLER`, `ADMIN`, `INSPECTOR`, `OPERATOR`, `ARBITRATOR`; user design §2, governance §5. A BUYER/SELLER account's role equals its organization's trading role (D132) |
| KYC state | user-service | `PENDING`, `VERIFIED`, `REJECTED`; user design §2 |
| Contract state | contract-service | `OFFERED`, `NEGOTIATING`, `SIGNED`, `ACTIVE`, `REPLACEMENT_PENDING`, `SUPERSEDE_REFUND_PENDING`, `ACTIVATION_REFUND_PENDING`, `SETTLED`, `TERMINATED`, `WITHDRAWN`, `SUPERSEDED`, `ACTIVATION_FAILED`; milestone design §3.1/§6.6 |
| Termination taxonomy | contract-service | `WITHDRAW_OFFER`, `MUTUAL_TERMINATION`, `MUTUAL_REPLACEMENT`, `TERMINATION_FOR_BREACH`, `TERMINATION_FOR_FORCE_MAJEURE`, `ACTIVATION_FAILURE`; milestone design §6.1 |
| Attribution roles | contract-service | `requestedBy` = `BUYER|SELLER|SYSTEM`; `allegedBreachingRole` and `finalBreachingRole` = `BUYER|SELLER|null`; milestone design §6.0/§6.4 |
| `BreachCase` state/severity | contract-service | `REPORTED`, `UNDER_REVIEW`, `RESOLVED`; `MINOR`, `MATERIAL`; milestone design §6.4 |
| Attribution decision source | contract-service | `SYSTEM`, `ADMIN`, `INSPECTOR_L1_5`, `INSPECTOR_L2`, `MUTUAL`; milestone design §6.4b |
| Breach reason | contract-service | Seller, buyer and no-fault codes from milestone design §6.4.1, including the sole quality code `QUALITY_BELOW_COMMITTED`; consumers do not derive eligibility from them |
| Legal profile | contract-service | `VN_COMMERCIAL_LAW`, `VN_CIVIL_LAW`; damages policies `COMMERCIAL_CUMULATIVE_IF_PROVEN`, `CIVIL_PENALTY_ONLY_UNLESS_EXPRESSLY_CUMULATIVE`, `EXPRESS_PENALTY_ONLY`; milestone design §2.1b |
| Commodity quality spec discriminator | product-service declaration; contract-service committed snapshot | `COFFEE` only for Phase 2 new writes; product §1/§8b and milestone §2.1c |
| Listing lifecycle | product-service | `DRAFT`, `AVAILABLE`, `PARTIALLY_COMMITTED`, `PAUSED`, `CLOSED`; full allocation uses `CLOSED` and seller-close/PAUSED is preserved across restore; product §8b.1 |
| Listing reservation state | product-service | `RESERVED`, `SIGNED_RELEASABLE`, `COMMITTED`, `RELEASED`; product §8b.2 |
| Coffee type | product/contract declaration, inspection measurement | `ARABICA`, `ROBUSTA`; exact mismatch may reject |
| Delivery allocation | contract-service | Responsibility `SELLER_DELIVERS|BUYER_COLLECTS`; risk/title transfer and cost-bearer values from `DeliveryTerms` OpenAPI |
| Organization | user-service | type `ENTERPRISE`, `HOUSEHOLD`; trading role `BUYER`, `SELLER` (one per organization); status `PENDING_REVIEW`, `VERIFIED`, `REJECTED`, `SUSPENDED`; user design §10 (D132) |
| Organization permission | user-service | `TRADE`, `SIGN`, `ADMINISTER`; `SIGN` only through a maker-checker authorization letter; user design §10.2 |
| Authorization letter | user-service | `IN_REVIEW`, `NEEDS_MORE_DOCUMENTS`, `ACTIVE`, `EXPIRED`, `REVOKED`, `REJECTED`; expiry ≤ 12 months; user design §10.4 |
| Representation basis | user-service (decides) / contract-service (stores on `Signature`) | `LEGAL_REPRESENTATIVE`, `AUTHORIZATION_LETTER`; signature §5 |
| Tax status | user-service | `VALID_ACTIVE`, `INVALID`, `INACTIVE`, `SOURCE_UNAVAILABLE`, `EXPIRED_RECHECK_REQUIRED`; user design §11 (Casso) |
| Toggleable consent | user-service | code `TERMS_OF_USE`, `TAX_LOOKUP`, `RFQ_AUTO_INTRODUCTION`, `LISTING_AUTO_INTRODUCTION`, `SHARE_ORIGINAL_DOCUMENTS`; scope `PLATFORM`, `ORGANIZATION_APPLICATION`, `RFQ`, `LISTING`, `CONTRACT`; action `GRANTED`, `WITHDRAWN`; user design §12 (D136). Action-bound consent stays with the action (contract-document-consent §4) |
| EUDR plot labels | product-service | `eudrStatus` `PASS`, `NOT_PASS`, `INCONCLUSIVE`, `PENDING` (listing = worst of its plots); `satelliteChange` `NOT_RUN`, `PENDING`, `NONE`, `DETECTED`, `INSUFFICIENT_DATA`; layer-3 `eudrConclusion` `NOT_DEFORESTATION`, `DEFORESTATION_CONFIRMED`, `STILL_INSUFFICIENT`; `sellerResponsibility` `NOT_INVOLVED`, `INVOLVED`, `UNKNOWN`; `legalLandUse` `CONFIRMED`, `NOT_CONFIRMED`, `UNKNOWN`; product §2.2.5–§2.2.6 (D134). Documents never yield `PASS` |
| EUDR evidence package | audit-service | `FROZEN`, `FINAL`, `GENERATION_FAILED`; kind `MAIN`, `ORIGINAL_DOCUMENTS_SUPPLEMENT`; hash-chain §8 (D135) |
| RFQ state | rfq-service | `DRAFT`, `OPEN`, `CLOSED`; close reason `BUYER_CLOSED`, `EXPIRED`; rfq design §2.1 (D130) |
| RFQ match criterion | rfq-service | `QUALITY` 40, `PRICE` 30, `AVAILABILITY_DATE` 15, `PROVINCE` 10, `QUANTITY` 5; threshold 75 on the unrounded score; rfq design §3 |
| Conversation | conversation-service | origin `RFQ`, `DIRECT_OFFER`; status `OPEN`, `READ_ONLY`; message type `TEXT`, `LISTING_CARD`, `AUTO_INTRODUCTION`, `SYSTEM`; conversation design §2 (D131) |
| Listing change type | product-service | `CREATED`, `UPDATED`, `REOPENED`, `CLOSED`, `SUSPENDED`, `UNSUSPENDED`, `EUDR_STATUS_CHANGED`; product §8d |
| Inspection requirement/cost policy | contract-service | `NONE_UNLESS_DISPUTED`, `MANDATORY_BEFORE_SETTLEMENT`; required tier `LEVEL_1_5|LEVEL_2`; cost policy is only `LOSER_PAYS` in Phase 2 |
| Price adjustment workflow | contract-service | Acceptance `BOTH_ACCEPT`; cutoff `BEFORE_FUNDING_REQUEST`; proposal `PENDING`, accepted record immutable |
| Signature role | contract-service | `BUYER`, `SELLER`; signature design §3 |
| Consent action / statement | owning business service; contract-service for golden flow | Action-specific values and versioned server-owned statement codes; contract-document-consent §4 |
| Contract document type/state | contract-service | `DRAFT_PREVIEW`, `PARTIALLY_SIGNED`, `FINAL_SIGNED_CONTRACT`, `ACTIVATION_CONFIRMATION`, `DELIVERY_RECEIPT`, `INSPECTION_RECORD`; state `PENDING|READY|FAILED`; contract-document-consent §5 |
| Milestone delivery state | contract-service | `CREATED`, `IN_PROGRESS`, `SELLER_WEIGHED`, `BUYER_RECEIVED`, `AWAITING_SELLER_RESPONSE`, `CONTESTED`, `FORCE_MAJEURE_PENDING_REVIEW`, `SETTLED`; milestone design §3.2 |
| Deposit state | escrow-service projection | `DEPOSIT_LOCKED`, `DEPOSIT_RELEASED`, `DEPOSIT_SEIZED`; milestone design §2.3 |
| Escrow milestone state (funding + settlement) | escrow-service projection, internal (not on any wire) | `FUNDING_PENDING`, `FUNDING_FAILED`, `LOCKED`, `SETTLING`, `SETTLED`; milestone design §6b, §7.1. Level 2 provisional settlement (#250) adds `PROVISIONALLY_RELEASED` (milestone design §3.2) |
| Ledger entry type | bank-service | `LOCK_BUYER_DEPOSIT`, `LOCK_SELLER_DEPOSIT`, `LOCK_MILESTONE`, `RELEASE_TO_SELLER`, `REFUND_TO_BUYER`, `DEPOSIT_FORFEITURE`, `CONTRACTUAL_PENALTY`, `DAMAGES_COMPENSATION`; bank design §2 |
| Ledger fund type | bank-service | `BUYER_DEPOSIT`, `SELLER_DEPOSIT`, `MILESTONE_PAYMENT`; bank design §2 |
| Remedy type | contract-service decision; serialized to escrow/bank | `NONE`, `PAYMENT_SETTLEMENT`, `PAYMENT_REFUND`, `DEPOSIT_FORFEITURE`, `CONTRACTUAL_PENALTY`, `DAMAGES_COMPENSATION`; milestone §6.7 and bank §2 |
| File channel/state | file-service | `DIRECT_UPLOAD`, `EMAIL_INTAKE`, `SYSTEM_GENERATED`; `PROCESSING`, `READY`, `FAILED`; file design §2 |
| Notification state/channel | notification-service | `PENDING`, `SENT`, `FAILED`; `EMAIL`; notification design §3 |
| Inspection tier/measurement status | inspection-service | `LEVEL_1_5`, `LEVEL_2`; `COMPLETE`, `INCONCLUSIVE`; inspection §2.3 |
| Quality disposition | contract-service | `CONFORMING`, `PARTIALLY_CONFORMING`, `NON_CONFORMING`, `INCONCLUSIVE`; derived from committed spec/deviation policy plus inspection measurement, never supplied by inspection-service |
| Audit source type | audit-service | Full catalog including `BREACH_REPORTED`, `REMEDY_FINALIZED`, `CONTRACT_TERMINATED`, `CONTRACT_DOCUMENT_GENERATED`; hash-chain §2.4 |
| Commodity | product-service category owner | `COFFEE` for Phase 2 new writes; legacy values may remain readable only; product §1/§9 |

## Superseded values

- `CANCELLED`, `contract.cancelled`, `cancel(initiatedBy)` and `initiatedBy`-as-fault are not canonical Phase 2 contract flow.
- `SEIZE_PENALTY` is retired; deposit forfeiture, contractual penalty and damages compensation are distinct.
- Boolean `penaltyAndDamagesCumulative` is retired; use `damagesPolicy`.
- `DELIVERED`, `confirmDelivery`, `ContractDeliveredEvent` and `contract.delivered` are Phase 1 dead paths.
- `REFUNDED_PARTIAL` and a persisted OTP status enum remain non-canonical.
- Inspector-owned `qualityDisposition` is retired. `InspectionSettlementResultV1` carries `measurementStatus` and typed actual metrics instead.

## Consumer rule

Eligibility is explicit: escrow executes `remedyLegs`; reputation reads `reputationEligible`; analytics and notification read `qualityDisposition` plus final attribution. No consumer derives fault, penalty, cost responsibility or lock eligibility from `requestedBy`, `flaggedBy`, `allegedBreachingRole` or a reason-code shortcut.
