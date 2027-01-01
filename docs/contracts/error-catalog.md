# Error Catalog

The design Markdown defines failure behavior and HTTP classes but does not define a shared JSON wire format. The consolidated SDS supplies the existing cross-service error envelope, and no authoritative design Markdown supersedes it. The contract therefore retains that envelope instead of introducing RFC 9457.

## Shared response format

```json
{
  "timestamp": "2026-07-05T09:12:33Z",
  "status": 409,
  "error": "Conflict",
  "code": "CONTRACT_ALREADY_SIGNED",
  "message": "Hợp đồng đã ở trạng thái SIGNED",
  "path": "/api/v1/contracts/{id}/sign",
  "traceId": "b7f3..."
}
```

Required fields: `timestamp`, `status`, `error`, `code`, `message`, `path`, and `traceId`.
Services must not put OTP, access tokens, or unnecessary PII in `message`.

## Canonical error codes approved for Phase 2 security contract

The following seven codes are the complete approved canonical list for the External Verifier kill-switch wire contract. No RFC 9457 conversion is allowed, and no additional canonical code is inferred from a prose example.

| Code | HTTP | Owner | Trigger |
|---|---:|---|---|
| `EXTERNAL_SIGNATURE_INVALID` | 401 | bank-service | ES256 signature does not verify |
| `EXTERNAL_KEY_UNKNOWN` | 401 | bank-service | `keyId` is not registered/known |
| `SIGNATURE_TIMESTAMP_OUT_OF_WINDOW` | 401 | bank-service | Timestamp outside ±300 seconds |
| `NONCE_REPLAYED` | 409 | bank-service | Persisted nonce is not unique |
| `SYSTEM_ALREADY_LOCKED` | 409 | bank-service | Emergency lock while system lock is active |
| `SYSTEM_NOT_LOCKED` | 409 | bank-service | Emergency unlock while system lock is not active |
| `PAYLOAD_TOO_LARGE` | 413 | bank-service | Emergency lock/unlock body over 65536 bytes, rejected before signature verification (D121) |

All other domain failures retain the SDS envelope and their HTTP class from the owning design; a new canonical code requires a later design decision.

## 409 Conflict families

Every `409 Conflict` belongs to exactly one of the following client-handling families. The family labels are conventions for classifying existing machine-readable `code` values; they do not rename those codes or change the shared error envelope.

| Family | Meaning | Client handling |
|---|---|---|
| `*_VERSION_MISMATCH` | The client's optimistic assumption about a particular data version is stale. | Reload the latest resource, rebuild the request from the new data/version, and then retry. |
| `*_STATE_CONFLICT` | The target aggregate has moved to a state in which the action is no longer valid. | Refresh the resource and treat the action as failed. Do not retry the unchanged request. |

Current explicit `409` codes occupy these slots:

| Code | Family |
|---|---|
| `LISTING_VERSION_MISMATCH` | `*_VERSION_MISMATCH` |
| `INSUFFICIENT_LISTING_QUANTITY` | `*_STATE_CONFLICT` |
| `CONTRACT_ALREADY_SIGNED` | `*_STATE_CONFLICT` |
| `NONCE_REPLAYED` | `*_STATE_CONFLICT` |
| `SYSTEM_ALREADY_LOCKED` | `*_STATE_CONFLICT` |
| `SYSTEM_NOT_LOCKED` | `*_STATE_CONFLICT` |
| `ROLE_SEPARATION_VIOLATION` | `*_STATE_CONFLICT` |
| `EMAIL_ALREADY_CLAIMED` | `*_STATE_CONFLICT` |
| `EMAIL_ALREADY_VERIFIED` | `*_STATE_CONFLICT` |
| `EMAIL_NOT_VERIFIED` | `*_STATE_CONFLICT` (createContract by a buyer, or proposeCategory by a seller, whose email is not verified; #473, #474) |
| `VERIFICATION_NOT_REQUESTED` | `*_STATE_CONFLICT` |
| `VERIFICATION_EXPIRED` | `*_STATE_CONFLICT` |
| `VERIFICATION_ATTEMPTS_EXHAUSTED` | `*_STATE_CONFLICT` |
| `VERIFICATION_RESEND_TOO_SOON` | `*_STATE_CONFLICT` |
| `VERIFICATION_DAILY_LIMIT` | `*_STATE_CONFLICT` (startRecoveryContacts: 5 codes already sent to this phone number today, D182) |
| `PHONE_ALREADY_CLAIMED` | `*_STATE_CONFLICT` (another account verified this phone, #876) |
| `PHONE_ALREADY_VERIFIED` | `*_STATE_CONFLICT` (a verified phone changes only through account recovery, #876) |
| `RECOVERY_ALREADY_PENDING` | `*_STATE_CONFLICT` (the account has another recovery request WAITING or OBJECTED, #876) |
| `RECOVERY_ACCOUNT_NOT_MATCHED` | `*_STATE_CONFLICT` (approving a recovery request that matched no account, #876) |
| `ACCOUNT_RECOVERY_STATE_CONFLICT` | `*_STATE_CONFLICT` (the recovery request is not at the step the decision needs, #876) |
| `MILESTONE_ACTION_NOT_ALLOWED` | `*_STATE_CONFLICT` |
| `CONTRACT_NOT_ACTIVE` | `*_STATE_CONFLICT` (getCounterpartyContact: contact details are shown only while the contract is ACTIVE, D186) |
| `WEIGH_CORRECTION_CLOSED` | `*_STATE_CONFLICT` |
| `EVIDENCE_NOT_READY` | `*_STATE_CONFLICT` (the file is still being scanned; the client may submit again once it is READY) |
| `EVIDENCE_REJECTED` | `*_STATE_CONFLICT` |
| `INSPECTION_REPORT_PENDING` | `*_STATE_CONFLICT` (mandatory or contested inspection has no confirmed report yet) |
| `BREACH_REPORT_TOO_EARLY` | `*_STATE_CONFLICT` (NON_DELIVERY before the delivery deadline or FAILURE_TO_RECEIVE before the receive window closes; the message names the first date, D125) |
| `FORCE_MAJEURE_CLAIM_LIMIT` | `*_STATE_CONFLICT` (a milestone takes at most two force majeure claims, the second only after a rejection, D127) |
| `SAME_ARBITRATOR` | `*_STATE_CONFLICT` (a contested #240 case must be decided by an ARBITRATOR other than the one who decided it, D125) |
| `RESOLUTION_MISMATCH` | `*_STATE_CONFLICT` (Arbitrator decision differs from the result computed from the report, D81) |
| `DISPUTE_EXIT_NOT_ALLOWED` | `*_STATE_CONFLICT` (concede or settlement outside the moments of milestone-escrow §3.4 D92: no open flag/dispute, a COMPLETE report already decides it, or the case came from mandatory inspection) |
| `REMEDY_RETRY_NOT_ALLOWED` | `*_STATE_CONFLICT` (OPERATOR retryRemedyLegs on a contract that is not ACTIVE, milestone-escrow §6.8 D93) |
| `SETTLEMENT_PROPOSAL_CONFLICT` | `*_STATE_CONFLICT` (a proposal is already open, the acceptance amount differs from it, the proposer accepts its own proposal, or there is no open proposal to withdraw, D57) |
| `CONSENT_CONTENT_MISMATCH` | `*_VERSION_MISMATCH` |
| `ORGANIZATION_MEMBER_STATE_CONFLICT` | `*_STATE_CONFLICT` (the member's or organization's state does not allow the action, e.g. removing the legal representative, or the account already belongs to an organization; #837) |
| `ORGANIZATION_INVITATION_STATE_CONFLICT` | `*_STATE_CONFLICT` (the invitation is decided, expired or already open, or its sender may no longer give what it offers; #837) |
| `ORGANIZATION_AUTHORIZATION_STATE_CONFLICT` | `*_STATE_CONFLICT` (a letter for this member is already in review, or the member needs none; #837) |
| `DEAD_LETTER_STATE_CONFLICT` | `*_STATE_CONFLICT` (the dead letter is not at the step the action needs, or its envelope cannot be read so it can only be parked; #258) |
| `SAME_ACTOR` | `*_STATE_CONFLICT` (decideDeadLetterReplay by the person who proposed it, #258) |
| `CONSENT_NOT_WITHDRAWABLE` | `*_STATE_CONFLICT` (setConsent withdraws TERMS_OF_USE while the account is in use, #851) |
| `CONVERSATION_READ_ONLY` | `*_STATE_CONFLICT` (conversation-service: RFQ conversation after the RFQ closed, CONTRACT conversation after its contract is final, D151) |
| `RFQ_NOT_OPEN` | `*_STATE_CONFLICT` (openRfqConversation on a CLOSED RFQ) |
| `OWN_LISTING` | `*_STATE_CONFLICT` (a buyer opens an RFQ conversation for its own organization's listing) |
| `NO_OPEN_DISPUTE` | `*_STATE_CONFLICT` (readConversationForDispute on an RFQ conversation, or on a CONTRACT conversation whose contract has no open dispute) |
| `IDEMPOTENCY_KEY_REUSED` | `*_STATE_CONFLICT` (sendConversationMessage, user-service writes: same Idempotency-Key with a different body) |
| `ORGANIZATION_REVIEW_STATE_CONFLICT` | `*_STATE_CONFLICT` (the review is not at the step the action needs, e.g. the maker's proposal was cancelled; or its approval is no longer possible: the letter has ended, the tax code has no organization, the member may not be suspended on this review; #836) |
| `ORGANIZATION_REVIEW_VERSION_MISMATCH` | `*_VERSION_MISMATCH` (another approval created the organization of this tax code meanwhile; reload the review, it is now a join) |
| `SAME_OPERATOR` | `*_STATE_CONFLICT` (approveOrganizationReview by the OPERATOR who proposed) |
| `ORGANIZATION_APPLICATION_STATE_CONFLICT` | `*_STATE_CONFLICT` (the account is already in an organization or has an open application) |
| `REPORT_NOT_OPENED` | `*_STATE_CONFLICT` (reviewLevel2Report before any OPERATOR opened the report file with downloadLevel2ReportFile, APPROVE and REJECT alike; #903) |
| `DOCUMENT_IN_USE` | `*_STATE_CONFLICT` (deleteMyKycDocument: the file belongs to an application or a change of representative that is not REJECTED) |

escrow-service also returns `404 CONTRACT_ESCROW_NOT_FOUND` (getContractEscrow on a contract that has no escrow) and `503 BANK_LEDGER_UNAVAILABLE` (the statement needs the bank ledger and it does not answer; retry later).

conversation-service also returns `403 NOT_RFQ_OWNER`, `403 LISTING_NOT_OWNED` and `404 CONVERSATION_NOT_FOUND` (a conversation the caller's organization may not see is a 404, so its existence is not revealed).

user-service also returns `403 TRADING_ROLE_MISMATCH` (the realm role differs from the application's `tradingRole`), `403 ORGANIZATION_PERMISSION_REQUIRED`, and `404 ORGANIZATION_NOT_FOUND`, `ORGANIZATION_APPLICATION_NOT_FOUND`, `ORGANIZATION_REVIEW_NOT_FOUND`, `ORGANIZATION_MEMBER_NOT_FOUND`, `ORGANIZATION_INVITATION_NOT_FOUND`, `ORGANIZATION_REVIEW_DOCUMENT_NOT_FOUND`. audit-service returns `503 SIGNING_CERTIFICATE_UNAVAILABLE` (D165).

Account recovery (#876) also returns `400 PHONE_NOT_VERIFIED` (registerUser), `400 RECOVERY_CONTACTS_NOT_VERIFIED` (submitAccountRecoveryRequest), `404 ACCOUNT_RECOVERY_REQUEST_NOT_FOUND` and `503 VERIFICATION_SMS_NOT_SENT`. Its public steps answer every refused code with the same `400 VERIFICATION_CODE_INVALID`.

All current catalog scenarios that can return `409` without naming a canonical code are `*_STATE_CONFLICT`: immutable terms after the first signature; stale or no-longer-acceptable price proposals; funding already requested; an adjustment already accepted; a milestone already `SETTLED` or `WITHDRAWN`; a case already resolved; OTP/challenge binding or superseded-challenge conflicts; reservation replay with different payload; pending supersede/refund transitions; maker-checker conflicts; and mandatory-inspection state conflicts. The same classification applies to any other state-transition or duplicate-with-different-state conflict in this catalog. If a `409` code is ambiguous, classify it as `*_STATE_CONFLICT`; refreshing instead of blindly retrying is the safer default.

An idempotency replay is not a `409`. Repeating a request that already succeeded with the same `Idempotency-Key` returns the original successful response; the idempotency-key mechanism owns that behavior and it must not be represented as a conflict. `NONCE_REPLAYED` is a security nonce rejection, not an idempotency-key replay, and the same signed command must not be resent with the reused nonce.

**Known limitation:** `ErrorEnvelope` does not include `currentState`; because the envelope has `additionalProperties: false` and is shared by every error response, clients must re-GET the resource when they need its current state.

## Stable transport categories

| Category | HTTP behavior | Retry | Owner/source | Verification trace |
|---|---|---|---|---|
| Authentication missing/invalid | `401` at Gateway/service boundary | Caller fixes credentials | `api-gateway-phase2-design.md` sections 2-3 | Matrix 13, 19 |
| Role/ownership denied | `403` | No automatic retry | Owning domain service; Gateway coarse role gate | Matrix 12, 16, 17, 21 |
| Public DTO or internal route violation | `403`/`404` | No retry | Gateway/user-service | Matrix 14, 21 |
| Validation failure | `400` | No retry without payload correction | Owning service | Matrix 22, 26b, 26c |
| Non-coffee scope or quality discriminator mismatch | `400` | Use `COFFEE` with the canonical coffee spec; other commodities are not Phase 2 writes | product/contract/inspection | Matrix 22, 27j |
| `LISTING_VERSION_MISMATCH` | `409` | Reread the listing, show the changed terms to the buyer, and submit the newly returned opaque token; never blind-retry | contract-service, token owned by product-service | Product §8b; milestone §2.1c |
| `INSUFFICIENT_LISTING_QUANTITY` | `409` | Reload the listing and let the buyer revise milestone quantities or abandon create; never blind-retry the unchanged request | product-service reservation, surfaced by contract-service | Product §8b.2; milestone §2.1d; Matrix 28 |
| Inspection cost policy other than `LOSER_PAYS` | `400` | Use the sole Phase 2 signed value | contract-service | Matrix 27o / 27h |
| Server-owned snapshot field supplied | `400` | Remove client `goodsTerms`/`totalContractValue`; reread server snapshot | contract-service | Matrix 27c |
| State transition conflict / immutable terms | `409` | No blind retry; reread state | contract/escrow/inspection | Matrix 3, 11c, 21b |
| Legacy draft missing new signed terms | `400`/controlled sign rejection | PATCH all required quality/delivery/inspection/pricing terms before initiating signature | contract-service | Matrix 27d |
| OTP expired/locked/invalid, superseded, or challenge binding mismatch | `403` or `409` as defined by the signature use case | Initiate one new challenge; an older otpId never becomes valid again | contract-service | Matrix 20, 21b, 21g |
| Consent action/subject/statement/content mismatch | `400`/`409` before side effect | Reload current statement/content and consent again; never reuse consent from another action/subject | owning service | Matrix 21h |
| Contract document not ready | `409` or metadata `PENDING/FAILED` | Poll document metadata or let durable generation retry; never repeat the signature | contract-service | Matrix 11v, 29c |
| Dependency unavailable on eligibility gate | `503` | Caller may retry with idempotency | user-service callers | Matrix 19, 21f |
| Bank/escrow transient failure | Event retry; API reports controlled failure | Retry failed leg/event only | escrow/bank | Matrix 1, 6, 11, 11b |
| Milestone funding failure | `FUNDING_FAILED`; seller clock remains paused | Retry failed funding leg; buyer cure window applies only to buyer-caused failure | escrow/contract | Matrix 11m |
| Price proposal outside signed band | `400`/`409` validation conflict | Propose a price inside the immutable inclusive band | contract-service | Matrix 27g |
| Price self-accept | `403` | Counterparty must accept using its own JWT | contract-service | Matrix 27g |
| Price accept after funding/cutoff or after prior acceptance | `409` | Reread milestone; funded/accepted price is final for the milestone | contract-service | Matrix 27g, 27h |
| Kill switch active | Controlled bank command failure | No retry until unlock | bank-service | Matrix 9 |
| Duplicate/replay | `200`/no-op for idempotent duplicate, or controlled conflict if state differs | Reuse original eventId only; preserve payload | Every consumer; bank/notification/audit rules | Matrix 1, 6, 7, 11o, 11q, 24 |
| Allegation not final | Controlled `409`/domain rejection; no money/reputation command | Resolve `BreachCase` or create Rổ A AttributionDecision first | contract-service | Matrix 11g, 26e, 26h |
| Legal penalty cap / incompatible damages policy | `400` validation failure | Correct `LegalProfile`/rates/evidence | contract-service remedy calculator | Matrix 11j, 11k |
| Supersede/refund pending conflict | `409`; state remains pending | Retry only outstanding refund/activation leg | contract/escrow/bank | Matrix 11l, 11p |
| File virus/parse failure | File becomes `FAILED`; business attachment cannot advance | Correct source and resubmit | file-service | Matrix 15 |
| File legal hold / retention deletion denied | Controlled rejection, file remains | No deletion retry while hold exists | file-service | Matrix 21d, 21e |
| Audit tamper/reconciliation mismatch | Operational alert; never mutate old evidence | Repair by append-only correction or investigation | audit/bank | Matrix 4, 5, 11d, 11e, 11f, 11q |
| Maker-checker violation | `403`/`409` | New proposal by a different actor | governance/reputation | Matrix 16, 17 |
| Mandatory inspection missing/inconclusive | Controlled `409`/domain pending result | Wait for confirmed complete report or continue existing inconclusive routing | contract/inspection | Matrix 26i, 27e, 27f |
| Duplicate quality money path | Controlled conflict/no-op; never a second bank leg | Keep `remedy.finalized` as the sole resolution trigger and suppress matching `milestone.settled` | contract/escrow | Matrix 27n / 27f |

## Resolution

`OC-09` is corrected: RFC 9457 and the generic codes previously added here were not authoritative. The retained envelope comes from `AgriContract_SDS_Full_v1.docx` section 3.1 (generated by `docs/phase_2/files/build04.js`), with design Markdown continuing to own HTTP/security behavior.
