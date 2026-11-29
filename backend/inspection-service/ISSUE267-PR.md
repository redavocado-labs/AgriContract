# Proposed title

feat(inspection): add Level 2 email intake and fail-closed operator review boundaries

# Proposed description

Email attachments and acknowledgement notices can now be recorded durably for OPERATOR review, reusing #266 commissions and the existing inspection report/File Service storage. Unmatched attachments remain PENDING_REVIEW with null commission identity. Case-ID confirmation and manual uploads are idempotent and attributed to the authenticated OPERATOR.

**Incomplete integration — do not merge or deploy as complete Issue 267 support.** Level 2 confirmation and its outbox publication are intentionally unavailable pending the two owner decisions below. No fabricated report hash or confirmation event is produced. Production rejection is also blocked by the current-state review guard; its local terminal transition is implemented and tested using verified-context fixtures.

## Implementation

- `Level2FileEventsConsumer` validates the frozen envelope and closed file/email payloads and dispatches to `Level2ReportIntake`. FileId receipts and report insertions commit together; notices deduplicate by envelope eventId and never create a File/report.
- `Level2EmailMatching` uses exact commissioned-email domain plus a unique confirmed case reference in the subject for automatic attachment association. Missing or ambiguous evidence remains unmatched. Labelled case/job references produce suggestions only; acknowledgements never assign themselves.
- `ReviewLevel2Reports`, `Level2IntakeStore` and `JdbcLevel2IntakeStore` implement application authorization, durable request idempotency, local review guards, terminal rejection attribution, notice handling and file binding using existing report/commission tables. `breach_case_id` is preserved separately from `intake_case_id`.
- `Level2IntakeController` implements exactly the six frozen admin paths; `Level2ReviewRequestParser` rejects unknown/duplicate/coerced fields and reuses the existing result parser/domain normalization. The security chain and `Level2Operator` enforce OPERATOR inside the service, including direct application calls.
- `Level2IntakeFiles` reuses the existing internal File Service client. Upload idempotency includes the bounded raw bytes, file hashes freeze at upload/intake, and submission checks the READY bytes against the stored hash. No second storage system is introduced.
- File queues use the existing retry classifier/DLX and monitored DLQs. A passive reconnect-aware binder waits for File Service's `agricontract.files` exchange. The existing attachment recovery path also retains committed pending email evidence.
- Additive V12 introduces only intake/notices/manual bindings/idempotency/review attribution and a unique Level 2 report file identity. V1–V11 files and Level 1.5 constraints remain intact.
- `InspectionHashes` supplies the existing SHA-256 file capability; existing canonical result/report hashing is preserved. No new Level 2 hash encoding is introduced.

## Dependencies and blockers

1. Base this proposed PR on `feat/266-level2-external-inspection-commission`, verified at `71171219351fae7b458b11ce6e32d8e5091b87c6` (PR #790 still open). After #266 merges, retarget to main and reconcile ancestry without duplicating its commits.
2. The frozen event contract explicitly says `LEVEL_2 composition not yet defined` for `actorOrSourceIdentity`. Design §2.3 gives no exact JSON/string encoding. Owner approval, exact canonical bytes and golden vectors are required before implementing final Level 2 confirmation/outbox writes. `Level2ReviewContracts.HashComposition` fails closed; passing that gate alone does not implement confirmation.
3. The review contract requires current milestone state and signed organisation validation. No approved internal current-context operation/projection exists in the inspected baseline. `Level2ReviewContracts.CurrentContext` fails closed; do not substitute the historical commissioning snapshot or invent an endpoint.
4. Once both contracts are supplied, implement atomic confirmation, final hashes/actor/time, commission transition and exactly one frozen outbox event. Confirmation/concurrent confirmation/outbox-failure rollback tests remain blocked and are not claimed as passing.
5. Live File mailbox/service integration, downstream Audit/Contract consumption and restricted production grants remain external checks. Inspection requires read/bind access to the File exchange and access to its new tables. See `LEVEL2-INTEGRATION.md` for the exact gaps and deployment notes.

## Verification evidence

Commands run from the repository root with Java 21.0.11, Maven 3.9.12, MySQL 8.0.42 and RabbitMQ 3.13 Testcontainers:

```text
mvn -B -f backend/pom.xml -pl inspection-service verify --no-transfer-progress
mvn -B -f backend/pom.xml -pl inspection-service -Dtest=Level2IntakeIntegrationTest,Level15ReportPersistenceTest#freshDatabaseHasAllMigrationsAndCompleteReportSchema,ArchitectureTest,TransactionArchitectureTest verify --no-transfer-progress
uv run --python 3.14 --with pyyaml --with jsonschema --with openapi-spec-validator python scripts/validate-contracts.py
git diff --check
```

The initial full run executed 617 tests: 615 passed, one obsolete V11 schema assertion failed, and one Mockito restubbing error occurred. Both were corrected. The final targeted `verify` passed **20 tests**, zero failures/errors/skips, and packaged the service successfully: 17 intake integration tests, the corrected Level 1.5 schema assertion, ArchitectureTest and TransactionArchitectureTest. It also covers the final reassociation guard and one added storage-failure/READY-boundary test. There are **618 distinct Inspection tests passing across these runs**, including 36 new tests; unaffected passing suites were retained to avoid another full run. Do not describe the initial full run as a successful final-HEAD full verification.

Exact logs (outside the source tree): `../issue267-verify.log` for the full run; `../issue267-final-verify.log` for the successful final targeted verify; `../issue267-contracts.log` for all five frozen contracts. `git diff --check` passed. No production/test source changed after the final targeted verification.

The new coverage comprises 17 strict contract/normalization/fail-closed tests, 17 HTTP/MySQL/security/concurrency/file-recovery tests, one actual RabbitMQ delivery/retry/DLQ test and one V11 upgrade test. Existing migrations exercise fresh V1–V12. Five frozen contract files validate unchanged. Shared Eventing 119, Web Error 8 and Calendar 33 passes are reused historical #266 evidence only. GitHub CI has not been claimed; no PR was created.

## Scope

All changes are under `backend/inspection-service/**`. No Contract/File/Audit/Notification/Reputation/Gateway/frontend or frozen contract changes. No settlement, dispute decision or escrow transition logic.

Closes #267

# Manual creation link

https://github.com/redavocado-labs/AgriContract/compare/feat%2F266-level2-external-inspection-commission...feat%2F267-level2-email-intake-review?expand=1

This file prepares the description only. No PR was created or merged.
