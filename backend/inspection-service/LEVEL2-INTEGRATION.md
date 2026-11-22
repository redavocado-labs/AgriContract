# Level 2 commissioning integration boundaries

The commissioning application service is not registered as an HTTP endpoint or wired for production invocation. The frozen OpenAPI contract has no initiate operation. The current Contract Service interfaces do not provide Inspection Service with an authoritative, atomic Level 2 routing decision together with the signed organization and canonical buyer/seller IDs. A contract-owned interface and its consistency semantics are needed before wiring this workflow.

User Service exposes `GET /internal/v1/users/{userId}` with `email` and `emailVerified`; the inspection client rejects unavailable, unverified, malformed or mismatched responses. This boundary has not been verified against a running User Service.

The design names a reusable allowlist but does not specify its administration interface, seed data or organization contact ownership. The new allowlist starts empty. Its current adapter rejects every contact lookup: a verified, authoritative organization contact source must be approved before enabling the operation. Manual accreditation verification is a human decision; the service does not call an accreditation API. Ad-hoc decisions are not added to the allowlist. BOA reusable-allowlist administration remains to be implemented.

The design permits multiple commissions per contract but does not specify an escalation identity or retry key. The application service does not deduplicate invocations or protect against the contract state changing after a remote read. Do not enable it until the owner defines an idempotency and concurrency boundary tied to the authoritative escalation. The audit event cannot carry the verification evidence under the frozen payload; it is retained in the local commission row.

Both event types still require verified bindings and consumers in the deployed RabbitMQ topology; producing an outbox row alone does not prove delivery. No Level 2 notification delivery or audit ingestion is asserted here.
