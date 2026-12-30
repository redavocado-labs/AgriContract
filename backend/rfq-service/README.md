# rfq-service

Buyer RFQs, scored matching and automatic introduction (D130). Design: `docs/design/rfq-service-phase2-design.md`.
API: `contracts/events/supplementary-services-api.yaml` (`/api/v1/rfqs/**`, `getRfqSummaryInternal`).
rfq-service never creates an offer and never reserves stock.

| | |
|---|---|
| Port | 8095 (DB `rfq-db` on 3320) |
| Publishes | `rfq.listing_introduced`, `rfq.updated`, `rfq.closed` on topic exchange `agricontract.rfq` (outbox) |
| Consumes | `contract.created/signed/withdrawn/terminated/activation_failed` (`agricontract.contracts`), `listing.changed` (`agricontract.events`), `user.staff_account_changed` (`agricontract.user`) |
| Queues | `rfq-svc.<routingKey>`, DLX `agricontract.rfq.dlx`, `.dlq` per queue, `DlqMonitor` |
| Dead letters | Moved to `dead_letter`; staff replay or park them under `/api/v1/admin/dlq/rfq/**` (governance design 8b.1). `contract.terminated` and `user.staff_account_changed` need an ADMIN |
| Calls | user-service `getOrganizationMembershipInternal`, `checkConsentInternal`; product-service `findListingMatchCandidates`; reputation-service `getPublicReputationSummaries` (by organization) |

Matching runs after a publish or an OPEN edit commits, and on `listing.changed`. A failed full match leaves
`rfq.matched_version < rfq.version`; a job retries it every minute. Another job closes RFQs past `expiresAt`.
Scores are `BigDecimal`; the threshold 75 compares the unrounded score.
