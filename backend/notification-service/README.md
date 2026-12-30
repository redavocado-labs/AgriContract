# notification-service (NestJS)

Migrated from the Spring Boot `notification-service`; see `docs/notification-service-nestjs-migration.md`
(done, M5).

**Status: M5 (cutover done), Phase 2 in progress.** The service consumes the 2 remaining Phase 1 queues, sends the same emails as the Java
service did and records them in `notification_logs`, with the same retry, dead-lettering and per-recipient deduplication.
Parity with Java was signed off in M4 (`docs/notification-service-parity-m4.md`). The Java service is
removed; tag `notification-java-final` is the rollback point (plan §7).

| Queue (`notification-svc.<key>`) | Recipients, in order |
| --- | --- |
| `category.approved`, `category.rejected` | proposer |

- The four Phase 1 contract queues (`contract.signed`, `.delivered`, `.cancelled`, `.disputed`) are retired
  (#398): contract-service no longer publishes the last three (V5), and publishes `contract.signed` as a Phase 2
  event (D38) the flat parser rejected, so each signature dead-lettered one message. The signed-contract email now
  comes from `notification.contract_anchor_requested`. Every start deletes those queues and their DLQs
  (`RETIRED_QUEUES` in `topology.ts`; a no-op once they are gone) and logs a warning naming any that still held
  messages. `ADMIN_EMAIL`, read only by the `contract.disputed` email, is gone with it.
- The three escrow queues (`escrow.locked`, `.released`, `.penalized`) are retired the same way (#421):
  escrow-service moved to the Phase 2 events and publishes none of them, so their parsers, use cases and the
  `/p1` templates behind them were dead code. They are in `RETIRED_QUEUES` too, so every start deletes them and
  their DLQs. `agricontract.escrow` is escrow-service's own exchange and is left declared;
  `notification-svc.escrow.dlx` is in use again for the escrow leg alert (D68, below). `ESCROW_LOCKED`,
  `ESCROW_RELEASED` and `ESCROW_PENALIZED` rows already in `notification_logs` keep those values.
- A payload that is not JSON, or misses a required field, goes to the DLQ at once (see
  `src/infrastructure/messaging/legacy-payload.parsers.ts` for the required fields).
- Each email (event + recipient + notification type) is claimed atomically in `notification_logs` before sending,
  so two deliveries of the same event never both send it. Each Phase 1 event sends one template, so this is one
  email per event and recipient, as before (#115). A delivery that finds a live claim (younger than 120s) is retried
  instead of acked; a `PENDING` claim older than that (sender died mid-send) can be taken over.
- A failed send is retried 3 times (5s, 10s), then dead-lettered; the log row is `FAILED` with `retry_count`.
- Logs carry the event id and a failure code (e.g. `EENVELOPE/550`), never a recipient address or payload text.
- Every 5 minutes a warning is logged while dead letters wait for replay or park (`dead_letter`), and for each DLQ
  that holds messages not stored there.
- On shutdown the consumers are cancelled and in-flight messages finish (up to 8s) before the channel and the
  database pool close.

### Language and format of every email (D146)

- Every subject and body is Vietnamese, the language of the platform's users. Each changed text took a new
  `template_version` (`/v2`): rows already in `notification_logs` keep naming the English text they sent.
- Money: dot-grouped, always a comma and two decimals (a longer fraction as sent), and `₫` (`1.700.000.000,00 ₫`; `vnd.ts`, SRS IV.2.1).
  Instants: `dd/MM/yyyy HH:mm:ss (giờ Việt Nam)` (`vietnam-time.ts`); UTC is no longer shown.
- Bodies go out as quoted-printable (`NodemailerEmailAdapter` forces it), never base64, so the ASCII lines
  (codes, ids, hashes) stay readable in the raw message. Subjects go out as RFC 2047 encoded words: the int-specs,
  the Bruno and ST helpers and the demo seed decode both (`test/support/mailhog.ts` here) before they compare
  text. Lines stay within 76 characters.
- Error messages, logs and enum codes quoted in a mail (`STRATEGIC_ABANDONMENT`, `LOCKED`) stay as they are.

### Signed-contract email (Phase 2, `notification.contract_anchor_requested`)

The first Phase 2 **notification command** (`contracts/events/notification-commands.yaml`
`contractAnchorRequested`, design §2.1 and §4). Unlike the Phase 1 events, a command is a full event envelope
and its addresses sit in `payload.recipients`, so the publisher — contract-service, in the verify-sign transaction
(#360) — decides who is written to and this service only validates, renders, sends and deduplicates.

| | |
| --- | --- |
| Queue | `notification-svc.notification.contract_anchor_requested` (DLX `notification-svc.contracts.dlx`) |
| Exchange, routing key | `agricontract.contracts`, `notification.contract_anchor_requested` |
| Recipients | every entry of `payload.recipients`, in order (buyer then seller today) |
| Row per email | `notification_type = CONTRACT_ANCHOR`, `template_version = contract-anchor/v2` |

- The queue, its DLQ and the DLX are already declared by contract-service (`ConsumerQueuesDeclaredAhead`), because
  its outbox publishes with `mandatory=true` and would stall on an event no queue receives. `topology.ts` declares
  them identically, so both declarations are the same and the messages waiting there are consumed.
- **The body carries the terms snapshot whole**, twice: once as the RFC 8785 (JCS) canonical line that
  `signedContentHash` is the SHA-256 of, so a recipient can hash that line and get the value printed above it,
  and once pretty-printed for reading, which the hash does not cover. `canonical-json.ts` rebuilds the canonical
  text from the parsed snapshot; its tests use the RFC's own sample and hashes computed with `org.erdtman.jcs`,
  the library contract-service signs with. This is the evidence mail, not the final document (the PDF is
  `notification.contract_document_ready_requested`, design §3.3). The command declares the snapshot as a plain
  object with no required field, so no template line reads a field out of it.
- `recipient_user_id` holds `recipients[].userId`, which the contract allows to be `null` (a contact without an
  account); the address alone identifies the recipient either way.
- Each recipient is claimed on its own, so a send that fails for the second recipient leaves the first `SENT` and
  the redelivery mails only the second. A command whose envelope or payload breaks the contract goes to the DLQ at
  once; the log names the field (and `recipients[i]`), never an address.
- `test/contract/notification-commands.contract.spec.ts` checks the parser against the contract file in both
  directions: nothing the contract accepts is dead-lettered, and nothing it rejects is mailed.

### Activation cancel requested (Phase 2, D42, `notification.activation_cancel_requested`)

| | |
| --- | --- |
| Queue | `notification-svc.notification.activation_cancel_requested` (DLX `notification-svc.contracts.dlx`) |
| Exchange, routing key | `agricontract.contracts`, `notification.activation_cancel_requested` |
| Recipients | every entry of `payload.recipients`: today only the party that did not ask |
| Row per email | `notification_type = ACTIVATION_CANCEL_REQUESTED`, `template_version = activation-cancel-requested/v2` |

- A party asked to cancel a SIGNED contract whose deposit lock failed. The email tells the other party who asked,
  that nobody breached so nobody is penalised, that asking too starts the refund at once, and from when the single
  request is enough (`oneSidedCancelAllowedFrom`, in Vietnam time) unless the requester withdraws it, and
  that the request lapses if the deposits get locked first (the contract then becomes active). A
  recipient who is not the other party (an OPERATOR, if the publisher adds one) gets the facts without the "you can"
  lines.
- Queue, DLQ and DLX are declared ahead by contract-service (`CANCEL_REQUESTED_QUEUE`), identically to `topology.ts`.
- Same claim, dedup, redelivery and dead-letter rules as the signed-contract email; lines stay within 76
  characters (quoted-printable, D146). `test/contract/activation-cancel-requested.contract.spec.ts` checks the
  parser against the contract in both directions.

### Deposits not locked (Phase 2, D42, `notification.contract_activation_failed_requested`)

| | |
| --- | --- |
| Queue | `notification-svc.notification.contract_activation_failed_requested` (DLX `notification-svc.contracts.dlx`) |
| Exchange, routing key | `agricontract.contracts`, `notification.contract_activation_failed_requested` |
| Recipients | every entry of `payload.recipients`: today the buyer and the seller |
| Row per email | `notification_type = CONTRACT_ACTIVATION_FAILED`, `template_version = contract-activation-failed/v2` |

- escrow-service ran out of lock retries for a SIGNED contract (`escrow.deposit_lock_failed`), so it stays SIGNED.
  The email says which deposit failed and the state of each (`DEPOSIT_LOCKED`, `LOCK_FAILED`, `NOT_REQUIRED` in
  words; another code as sent; anything else as "not reported"), that nobody breached so nobody is penalised, and
  only the next steps `nextActions` lists: an Operator may retry the lock (the contract then becomes active and
  every cancel request lapses), and each party may request the cancel, with the instant from which one request is
  enough (`oneSidedCancelAllowedFrom`, in Vietnam time). A recipient who is not a party reads "each party
  can" instead of "you can".
- Every report is a new command (new `eventId`), so a retry cycle that fails again mails the parties again.
- Queue, DLQ and DLX are declared ahead by contract-service (`ACTIVATION_FAILED_QUEUE`), identically to
  `topology.ts`, so commands written before this consumer existed are delivered when it starts.
- Same claim, dedup, redelivery and dead-letter rules as the signed-contract email; lines stay within 76
  characters (quoted-printable, D146). `test/contract/contract-activation-failed-requested.contract.spec.ts`
  checks the parser against the contract in both directions.

### Offer withdrawn (Phase 2, D43, `notification.contract_terminated_requested`)

| | |
| --- | --- |
| Queue | `notification-svc.notification.contract_terminated_requested` (DLX `notification-svc.contracts.dlx`) |
| Exchange, routing key | `agricontract.contracts`, `notification.contract_terminated_requested` |
| Recipients | every entry of `payload.recipients`: for a withdrawal, only the party that did not withdraw; for an expired offer (D139), both |
| Row per email | `notification_type = OFFER_WITHDRAWN`, `template_version = offer-withdrawn/v3` |

- The command carries every termination type; the parser checks all of them against the contract, and each has its
  own template and kind. The `WITHDRAW_OFFER` email says who withdrew (buyer or seller), or that the offer expired when
  `requestedBy = SYSTEM` (no party and no number of days named), that the contract can no longer be signed, that
  nobody is penalised since no deposit was locked, and that the reserved quantity goes back to the listing.
- A command its template cannot render (a breach with no party at fault, a no-fault type that names one, a
  replacement without the new contract) is dead-lettered at once as
  `Unsupported notification.contract_terminated_requested command: <reason>`, unsent, instead of being acked.
- Queue, DLQ and DLX are declared ahead by contract-service (`TERMINATED_REQUESTED_QUEUE`), identically to
  `topology.ts`, so withdrawals made before this consumer existed are mailed when it starts.
- Same claim, dedup, redelivery and dead-letter rules as the signed-contract email; lines stay within 76
  characters. `test/contract/contract-terminated-requested.contract.spec.ts` checks the parser against the
  contract in both directions.

### KYC result (Phase 2, `notification.user_kyc_result_requested`)

| | |
| --- | --- |
| Queue | `notification-svc.notification.user_kyc_result_requested` (DLX `notification-svc.user.dlx`) |
| Exchange, routing key | `agricontract.user`, `notification.user_kyc_result_requested` |
| Recipients | `payload.recipientEmail` alone: the user whose organisation was decided (no `payload.recipients`) |
| Row per email | `notification_type = USER_KYC_RESULT`, `template_version = user-kyc-result/v2` |

- The first command from user-service (`OutboxKycResultPublisher`), on its own exchange: a new `TOPOLOGY` row,
  with its own DLX. An Admin verified or rejected the user's KYC. The email names the organisation, the result
  (subject and body), for a rejection the reason the Admin gave (user-service requires one; "Không nêu lý do."
  if a command lacks it), and when the decision was taken, in Vietnam time. A reason sent with a
  verification is not shown. It promises no next step: user-service can move a rejected profile back to PENDING,
  but no endpoint does that yet.
- **No queue is declared ahead.** user-service declares the exchange, not our queue, and its outbox poller treats
  an unroutable publish as a failure: it stops at that row, holding back every row after it, and retries on each
  poll. So decisions taken before this service first starts wait in user-service's outbox, and are delivered once
  `topology.ts` has declared the queue.
- Every decision is a new command (new `eventId`): a user rejected, then verified after resubmitting, gets two
  emails.
- Same claim, dedup, redelivery and dead-letter rules as the signed-contract email; the address, the organisation
  name and the reason are never logged. Lines stay within 76 characters; the name and the reason are quoted as
  sent.
  `test/contract/user-kyc-result-requested.contract.spec.ts` checks the parser against the contract in both
  directions.

### Account locked or unlocked (Phase 2, `notification.user_lock_changed_requested`)

| | |
| --- | --- |
| Queue | `notification-svc.notification.user_lock_changed_requested` (DLX `notification-svc.user.dlx`) |
| Exchange, routing key | `agricontract.user`, `notification.user_lock_changed_requested` |
| Recipients | `payload.recipientEmail` alone: the user whose lock changed |
| Row per email | `notification_type = USER_LOCK_CHANGED`, `template_version = user-lock-changed/v2` |

- user-service publishes it (`OutboxLockChangePublisher`) once it has applied a `reputation.locked` or
  `reputation.unlocked`; a stale revision it ignores publishes nothing. `effectiveUntil` is the lock stored after
  the change, so the email has three cases:
  - `LOCKED`: locked until `effectiveUntil` (Vietnam time), and while locked the user cannot create
    listings or offers, nor sign contracts (user-service design §3);
  - `UNLOCKED` with `null`: no lock is left;
  - `UNLOCKED` with a date: one lock was lifted but another still applies until then; the email does not say
    "unlocked".
- `reasonCode` is quoted as sent (`(không nêu)` if empty): its values have no agreed wording.
- Same row, DLX and caveat as the KYC result: no queue is declared ahead, so lock changes applied before this
  service first starts wait in user-service's outbox. Same claim, dedup, redelivery and dead-letter rules as the
  signed-contract email; lines stay within 76 characters (quoted-printable, D146).
  `test/contract/user-lock-changed-requested.contract.spec.ts` checks the parser against the contract in both
  directions.

### Organisation authority notices (Phase 2, `notification.organization_authority_notice_requested`, D132)

| | |
| --- | --- |
| Queue | `notification-svc.notification.organization_authority_notice_requested` (DLX `notification-svc.user.dlx`) |
| Exchange, routing key | `agricontract.user`, `notification.organization_authority_notice_requested` |
| Recipients | `payload.recipientContact` alone; `recipient_user_id` is `NULL`: a legal representative may have no account |
| Row per email | one `notification_type` and `template_version` per `noticeType` (table below) |

| `noticeType` | `notification_type` | `template_version` |
| --- | --- | --- |
| `AUTHORITY_GRANTED` | `ORGANIZATION_AUTHORITY_GRANTED` | `org-authority-granted/v1` |
| `AUTHORIZATION_EXPIRING_7_DAYS` | `ORGANIZATION_AUTHORIZATION_EXPIRING_7_DAYS` | `org-authorization-expiring-7-days/v1` |
| `AUTHORIZATION_EXPIRING_2_DAYS` | `ORGANIZATION_AUTHORIZATION_EXPIRING_2_DAYS` | `org-authorization-expiring-2-days/v1` |
| `AUTHORIZATION_EXPIRED` | `ORGANIZATION_AUTHORIZATION_EXPIRED` | `org-authorization-expired/v1` |
| `CONTRACT_SIGNED_ON_BEHALF` | `ORGANIZATION_CONTRACT_SIGNED_ON_BEHALF` | `org-contract-signed-on-behalf/v1` |
| `NO_SIGNER_LEFT` | `ORGANIZATION_NO_SIGNER_LEFT` | `org-no-signer-left/v1` |
| `MEMBER_REMOVED` | `ORGANIZATION_MEMBER_REMOVED` | `org-member-removed/v1` |

- user-service publishes one command per recipient (user-service design §10.4–10.5). The email names the
  organisation, the member, the permissions (`giao dịch`, `ký`, `quản trị`, each once) and the expiry in Vietnam
  time, the contract for `CONTRACT_SIGNED_ON_BEHALF` and the number of waiting signing tasks for `NO_SIGNER_LEFT`.
- To a `LEGAL_REPRESENTATIVE`, while the authority is still in force (granted, expiring, signed on behalf), it ends
  with the "Không phải tôi ủy quyền / Thu hồi ngay" link:
  `{WEB_APP_URL}/representative-request?noticeToken={revokeLinkToken}` (the bare path when there is no token). To a
  `MEMBER` or `ADMINISTRATOR` it links `WEB_APP_URL` instead. Neither the path nor the page exists in the
  frontend yet (raised on #841).
- **Email only.** The contract allows a phone number in `recipientContact`; this service has no SMS channel until
  #879, so such a command is dead-lettered (`sends no SMS yet (#879)`) and can be replayed from the DLQ then. The
  dead-letter log quotes neither the number nor the names.
- Same claim, dedup, redelivery and dead-letter rules as the signed-contract email; lines stay within 76
  characters except the link. `test/contract/organization-commands.contract.spec.ts` checks the parser against
  the contract in both directions.

### Organisation invitation (Phase 2, `notification.organization_invitation_requested`, D132)

| | |
| --- | --- |
| Queue | `notification-svc.notification.organization_invitation_requested` (DLX `notification-svc.user.dlx`) |
| Exchange, routing key | `agricontract.user`, `notification.organization_invitation_requested` |
| Recipients | `payload.recipientEmail` alone, with no user id: the invitee may have no account |
| Row per email | `notification_type = ORGANIZATION_INVITATION`, `template_version = org-invitation/v1` |

- The email names the organisation, the invited permissions (`TRADE`, `ADMINISTER`; none means view only) and
  when the invitation expires, and says how to accept at `WEB_APP_URL`. An invitation never grants `SIGN`: the
  contract and the parser both refuse it, and the email says signing comes only with an approved authorization.

### Staff account changed (Phase 2, `notification.staff_account_changed_requested`, D141)

| | |
| --- | --- |
| Queue | `notification-svc.notification.staff_account_changed_requested` (DLX `notification-svc.user.dlx`) |
| Exchange, routing key | `agricontract.user`, `notification.staff_account_changed_requested` |
| Recipients | `payload.recipients`: every ADMIN but the actor, chosen by user-service; any other role dead-letters the command before anyone is mailed |
| Row per email | `notification_type = STAFF_ACCOUNT_CHANGED`, `template_version = staff-account-changed/v1` |

- One subject per `action` (`CREATED`, `LOCKED`, `UNLOCKED`). The email names the account, its role, the actor
  (by id), the time in Vietnam time and the reason (`(không nêu)` if none), so a fake staff account cannot be
  created unseen (user-service design §13). Every recipient is tried even if the email to one fails.

### Inspector licence reminder (Phase 2, `notification.inspector_licence_reminder_requested`, D141)

| | |
| --- | --- |
| Queue | `notification-svc.notification.inspector_licence_reminder_requested` (DLX `notification-svc.user.dlx`) |
| Exchange, routing key | `agricontract.user`, `notification.inspector_licence_reminder_requested` |
| Recipients | `payload.recipients`: the INSPECTOR and the OPERATORs; any other role dead-letters the command |
| Row per email | `notification_type = INSPECTOR_LICENCE_REMINDER`, `template_version = inspector-licence-reminder/v1` |

- 7 days (`DAYS_7`) and 2 days (`DAYS_2`, "the last reminder") before the expiry; the INSPECTOR and the OPERATOR
  each get their own text.
- **Deduplicated on the licence, not the event**, as the contract's key says (inspectorUserId + expiresAt + stage):
  `event_id` is a UUID derived from those three, so the same reminder published twice is mailed once, and a
  licence renewed to a new expiry is reminded again.

### Account recovery notice (Phase 2, `notification.account_recovery_notice_requested`, D141)

| | |
| --- | --- |
| Queue | `notification-svc.notification.account_recovery_notice_requested` (DLX `notification-svc.user.dlx`) |
| Exchange, routing key | `agricontract.user`, `notification.account_recovery_notice_requested` |
| Recipients | `payload.recipients`: the account's old email and the other members of its organisation, BUYER or SELLER only |
| Row per email | `notification_type = ACCOUNT_RECOVERY_NOTICE`, `template_version = account-recovery-notice/v1` |

- One subject and text per `stage` (`REQUESTED`, `STOPPED`, `COMPLETED`, `RECOVERED_BY_PHONE`). The recipient
  whose `userId` is the account reads "your account"; the other members read "a member's account", with its id.
- `REQUESTED` gives the end of the wait (`waitUntil`, or "2 business days") and the "Không phải tôi" link
  `{WEB_APP_URL}/account-recovery/objection?requestId=…&token=…`; without a token or request id it says to tell the
  operators instead. The page path is not defined in the frontend yet (raised on #879).
- `RECOVERED_BY_PHONE` warns that the phone may have been taken over (SIM re-issue) and tells the old email it no
  longer signs in.

### Listing suspended or unsuspended (Phase 2, `notification.listing_moderation_requested`, D158)

| | |
| --- | --- |
| Queue | `notification-svc.notification.listing_moderation_requested` (DLX `notification-svc.events.dlx`) |
| Exchange, routing key | `agricontract.events`, `notification.listing_moderation_requested` |
| Recipients | `payload.recipientEmail` alone: the seller of the listing (no `payload.recipients`) |
| Row per email | `notification_type = LISTING_MODERATION`, `template_version = listing-moderation/v1` |

- product-service publishes it in the transaction of `suspendListing` or `unsuspendListing`, on its outbox
  exchange with the category events. `action` picks the text: `SUSPENDED` says the listing is hidden, takes no new
  offers, and that offers and contracts already holding quantity go on; `UNSUSPENDED` says it is back as it was.
  Both quote the OPERATOR's `reason` (required for both) and give the time in Vietnam time.
- One type for both actions, as the contract's dedup key is `eventId + recipientEmail + LISTING_MODERATION`; every
  suspension and every unsuspension is a new command and a new email. It is also on the in-app bell (design §11.2, D161).
- Mails are plain text, so the reason and the product name, both free text, are quoted as typed and never become
  HTML; the product name is kept on one line in the subject. Neither, nor the address, is logged.
  `test/contract/listing-moderation-requested.contract.spec.ts` checks the parser against the contract in both
  directions.

### Level 1.5 inspection waiting for an inspector (Phase 2, `notification.level1_5_assignment_waiting_requested`, D49)

| | |
| --- | --- |
| Queue | `notification-svc.notification.level1_5_assignment_waiting_requested` (DLX `notification-svc.inspection.dlx`) |
| Exchange, routing key | `agricontract.inspection`, `notification.level1_5_assignment_waiting_requested` |
| Recipients | `OPERATOR_EMAIL` (design §7 `notification.operatorEmail`) alone: the command names nobody |
| Row per email | one kind per `stage`, `recipient_user_id` null (an address, not an account): |
| | `WAITING_STARTED` → `LEVEL1_5_WAITING_STARTED`, `level1-5-waiting-started/v2` |
| | `STILL_WAITING` → `LEVEL1_5_STILL_WAITING`, `level1-5-still-waiting/v2` |
| | `ASSIGNED` → `LEVEL1_5_ASSIGNED_AFTER_WAIT`, `level1-5-assigned-after-wait/v2` |
| | `CANCELLED` (#493, D57) → `LEVEL1_5_WAITING_CANCELLED`, `level1-5-waiting-cancelled/v2` |

- inspection-service publishes it (#439) when a Level 1.5 request finds no inspector: once when the wait starts,
  at most once per business day while it lasts, once when an inspector is assigned, or once when the request is
  cancelled because the dispute ended (concession or agreed settlement) while it was still waiting. Each is its
  own command, so each is its own email; a replayed `eventId` sends once.
- The body gives `contractId`, `milestoneId`, the `reason` in plain words (`NO_ELIGIBLE`: no inspector is
  eligible; `ALL_EXCLUDED`: every eligible inspector already had this milestone) and `waitingSince` in Vietnam
  time. While waiting, it tells the Operator to ask an Admin for more INSPECTOR accounts and never to pick
  an inspector by hand. No stage names an inspector.
- **`OPERATOR_EMAIL` unset or blank**: the service starts with a warning, and every one of these commands is
  dead-lettered at once (no retry) with `OPERATOR_EMAIL is not set, so this operator alert has no recipient`.
  Set the variable, restart, and replay the dead letters. Compose defaults it to
  `operator@agricontract.local`, which MailHog catches.
- `agricontract.inspection` follows the `agricontract.<service>` convention: inspection-service has no outbox
  yet, and #439 must publish there and declare this queue, its DLQ and the DLX ahead with these exact names and
  options. Until then nothing arrives here.
- Same claim, dedup, redelivery and dead-letter rules as the signed-contract email; lines stay within 76
  characters (quoted-printable, D146). `test/contract/level15-assignment-waiting-requested.contract.spec.ts`
  checks the parser against the contract in both directions.

### Level 1.5 inspector assignment (Phase 2, `notification.level1_5_inspector_assignment_requested`, D57)

| | |
| --- | --- |
| Queue | `notification-svc.notification.level1_5_inspector_assignment_requested` (DLX `notification-svc.inspection.dlx`) |
| Exchange, routing key | `agricontract.inspection`, `notification.level1_5_inspector_assignment_requested` |
| Recipients | `payload.recipients`: exactly one, role `INSPECTOR` |
| Row per email | one kind per `stage`, `recipient_user_id` = the inspector's `userId`: |
| | `ASSIGNED` → `LEVEL1_5_INSPECTOR_ASSIGNED`, `level1-5-inspector-assigned/v2` |
| | `CANCELLED` → `LEVEL1_5_INSPECTOR_CANCELLED`, `level1-5-inspector-cancelled/v2` |

- inspection-service publishes it (#493) to the inspector it picked: `ASSIGNED` once per assignment, `CANCELLED`
  once if the assignment ends because the dispute ended (concession or agreed settlement). Each is its own
  command, so each is its own email; a replayed `eventId` sends once.
- `ASSIGNED` gives `contractId`, `milestoneId`, `commissionId`, `reportDueAt` and `freeCancelUntil` in Vietnam time, and tells the inspector not to start before `freeCancelUntil`: until then the case may still be
  cancelled. `CANCELLED` says the case is closed and no visit or report is needed.
- **A second recipient, or a role other than `INSPECTOR`, is dead-lettered at once** (the contract allows one
  inspector only); the log names the problem, never the address.
- Same exchange and DLX as the waiting alert; inspection-service declares this queue ahead too, with these exact
  names and options. Same claim, dedup, redelivery and dead-letter rules as the other commands; lines stay within
  76 characters. `test/contract/level15-inspector-assignment-requested.contract.spec.ts` checks the parser
  against the contract in both directions.

### Escrow leg alert (Phase 2, `notification.escrow_leg_alert_requested`, D68)

| | |
| --- | --- |
| Queue | `notification-svc.notification.escrow_leg_alert_requested` (DLX `notification-svc.escrow.dlx`) |
| Exchange, routing key | `agricontract.escrow`, `notification.escrow_leg_alert_requested` |
| Recipients | `OPERATOR_EMAIL` (design §7 `notification.operatorEmail`) alone: the command names nobody |
| Row per email | one kind per `stage`, `recipient_user_id` null (an address, not an account): |
| | `STUCK` → `ESCROW_LEG_STUCK`, `escrow-leg-stuck/v2` |
| | `RESOLVED` → `ESCROW_LEG_RESOLVED`, `escrow-leg-resolved/v2` |
| | `RETURN_EXHAUSTED` → `ESCROW_LEG_RETURN_EXHAUSTED`, `escrow-leg-return-exhausted/v2` |

- escrow-service's leg monitor publishes it (#528, milestone-escrow design §3.1b): `STUCK` once per waiting
  episode when a deposit leg waits on the bank (`REQUESTED`, `CANCEL_PENDING`, `RETURN_REQUESTED`) past
  `escrow.leg-monitor.stuck-after`; `RESOLVED` once when that leg gets its bank result; `RETURN_EXHAUSTED` once
  when a return failed with no resend left. Each is its own command, so each is its own email; a replayed
  `eventId` sends once.
- Every mail gives `contractId`, `legId`, `legKind`, `party`, `legStatus` (with what it means), `amount` (digits
  grouped as text, never through a float, as `1.700.000,00 ₫`), `bankCommandEventId` and `since` in Vietnam time
  ("Chờ từ", or "Lần hoàn thất bại gần nhất" for `RETURN_EXHAUSTED`). `STUCK` adds how to read the bank log for
  the bank command id: a `bank_command_replay_mismatch` line, a ledger line (result lost on the way back), or
  nothing (the command never reached the bank: check the escrow outbox and the DLQs).
- Any `legStatus` parses with any `stage`: which status a stage is sent in is escrow's rule.
- **`OPERATOR_EMAIL` unset or blank**: dead-lettered at once, as the Level 1.5 waiting alert above.
- Same claim, dedup, redelivery and dead-letter rules as the other commands; lines stay within 76 characters.
  `test/contract/escrow-leg-alert-requested.contract.spec.ts` checks the parser against the contract in both
  directions; `notify-escrow-leg-alert.int-spec.ts` sends every stage through MySQL and MailHog.

### Escrow remedy alerts (Phase 2, `notification.escrow_remedy_leg_alert_requested` and `notification.escrow_remedy_rejected_requested`, D93)

| | |
| --- | --- |
| Queues | `notification-svc.notification.escrow_remedy_leg_alert_requested`, `notification-svc.notification.escrow_remedy_rejected_requested` (DLX `notification-svc.escrow.dlx`) |
| Exchange, routing keys | `agricontract.escrow`, the two eventTypes |
| Recipients | `OPERATOR_EMAIL` (design §7 `notification.operatorEmail`) alone: neither command names anybody |
| Row per email | `recipient_user_id` null (an address, not an account): |
| | remedy leg alert → `ESCROW_REMEDY_LEG_FAILED`, `escrow-remedy-leg-failed/v2` |
| | remedy rejected → `ESCROW_REMEDY_REJECTED`, `escrow-remedy-rejected/v2` |

- escrow-service publishes both (#609, milestone-escrow design §6.8, the terminal money guard). The contract
  stays `ACTIVE` until every remedy leg has completed, so each alert is about a contract that cannot settle or
  terminate yet.
- **Remedy leg alert**, once per leg the bank refused with no resend left: `contractId`, `remedyDecisionId`,
  `remedyLegId`, the payee `party`, `amount` (grouped as text, + `VND`), `bankCommandEventId` to grep the bank
  log for, and `since` in Vietnam time. It tells the operator to fix the cause (kill switch, bank error),
  then press resend: `POST /api/v1/contracts/{contractId}/remedy/retry-legs`, which resends every failed leg of
  the contract with its original bank command id; amount and payee cannot be changed there.
- **Remedy rejected**, once per decision escrow refused as a whole (its legs exceed the money still locked, so
  no bank command went out): `contractId`, `remedyDecisionId`, `rejectedAt` and escrow's `reason` (1 to 500
  characters, word-wrapped to 72 columns). It says there is no platform action and it needs a developer. A
  `reason` out of bounds is dead-lettered with its length in the log, never its words.
- Strict parsers: a missing or extra payload field (`recipients`, or the deposit alert's `legStatus`/`stage`)
  is dead-lettered at once. **`OPERATOR_EMAIL` unset or blank**: dead-lettered at once, as the alerts above.
- Same claim, dedup (by `eventId`), redelivery and dead-letter rules as the other commands; fixed lines stay
  within 76 characters. `test/contract/escrow-remedy-leg-alert-requested.contract.spec.ts` and
  `escrow-remedy-rejected-requested.contract.spec.ts` check the parsers against the contract in both
  directions; `notify-escrow-remedy-alerts.int-spec.ts` sends both through MySQL and MailHog.

### OTP email endpoint (Phase 2, #114)

`POST /internal/v1/notifications/otp-email` (`golden-flow-api.yaml` `sendOtpEmail`, design §2.2): contract-service
and user-service send an OTP synchronously. Service-to-service only: the caller sends `SERVICE_INTERNAL_SECRET` in
`X-Internal-Secret`, and the gateway never routes `/internal/**`.

The optional `purpose` (D42) picks the email; each has its own subject, template and `notification_type`, with the
same dedup and log rules:

| `purpose` | Sent by | The code confirms | `notification_type` | `template_version` |
| --- | --- | --- | --- | --- |
| `SIGN_CONTRACT` (or absent, as contract-service sends a signing code) | contract-service | signing the contract | `CONTRACT_SIGNING_OTP` | `otp-email/v2` |
| `CANCEL_ACTIVATION` | contract-service | a party's request to cancel a signed contract whose deposit lock failed | `ACTIVATION_CANCEL_OTP` | `otp-activation-cancel/v2` |
| `CONCEDE_DISPUTE` (#493, D57) | contract-service | accepting the other party's position in a milestone dispute | `CONCEDE_DISPUTE_OTP` | `otp-concede-dispute/v2` |
| `SETTLE_DISPUTE` (#493, D57) | contract-service | proposing or accepting an agreed settlement amount in a milestone dispute | `SETTLE_DISPUTE_OTP` | `otp-settle-dispute/v2` |
| `CONFIRM_MUTUAL_TERMINATION` (#841, D137) | contract-service | agreeing to the other party's proposal to end the contract by agreement | `CONFIRM_MUTUAL_TERMINATION_OTP` | `otp-confirm-mutual-termination/v2` |
| `TERMINATE_FOR_BREACH` (#841, D137) | contract-service | ending the contract for the other party's breach, after a decision in force | `TERMINATE_FOR_BREACH_OTP` | `otp-terminate-for-breach/v1` |
| `VERIFY_EMAIL` (#344, D45) | user-service | the email address given at registration | `VERIFY_EMAIL_OTP` | `otp-verify-email/v2` |

Any other value, `null` included, is a `400`. `contractId` and `signedContentHash` depend on the purpose, as the
contract's `if/then/else` says: required for the six contract purposes (and when `purpose` is absent or invalid),
and a `400` if either is sent with `VERIFY_EMAIL`. The verify-email mail has the code and its expiry only, with no
contract line and no fingerprint.

| Response | When |
| --- | --- |
| `200`, empty body | The mail server accepted the email, now or for an earlier call with the same `requestId` |
| `400 VALIDATION_ERROR` | Body is not JSON or does not match `OtpEmailRequest`; the message names fields, never values |
| `401 UNAUTHORIZED` | Missing or wrong `X-Internal-Secret` |
| `502 OTP_EMAIL_PROVIDER_FAILED` | The mail server did not accept it; nothing is retried later |
| `503 OTP_EMAIL_IN_PROGRESS` | Another call with the same `requestId` is sending it right now |
| `503 NOTIFICATION_LOG_UNAVAILABLE` | `notification_logs` could not be written; nothing was sent |

Errors use the shared envelope (`timestamp, status, error, code, message, path, traceId`).

- **Idempotent by `requestId`** (the caller's `otpId`): each call is claimed in `notification_logs` with
  `event_id = requestId` before sending. A repeated call after `SENT` returns 200 without a second email; after
  `FAILED` it sends again (the caller asked); while another call holds the claim it returns 503 at once.
- **The OTP is never stored or logged.** `body` holds a placeholder; logs carry the `requestId` and a failure code.
  The code is the only line of its own in the email, and the subject does not contain it.
- **Short SMTP timeouts** (1s connect, 1s greeting, 2.5s inactivity) so a failure comes back before the caller's
  read timeout of at least 5s (#167).
- Stricter than the contract, which only says `string`: `requestId` is at most 36 characters of `[A-Za-z0-9._:-]`
  (it is stored in `event_id`, `VARCHAR(36)`, and logged); `recipientUserId` and `contractId` are 1–255 characters.
  `test/contract/otp-email-request.contract.spec.ts` checks the fields and verdicts against the contract file.
- Since the V2 migration (#115) these rows carry the `notification_type` of their purpose (table above) and
  `event_type = notification.otp_email_requested`; OTP rows written before V2 were backfilled like any Phase 1
  row. `recipient_user_id` holds the caller's `recipientUserId` and `template_version` the template that
  rendered the mail.

**Known limitations.** The SMTP inactivity timeout restarts whenever the server answers, so a server that answers
slowly can take longer than 5s; and a mail the server accepted just as the caller gave up is still delivered. Both
can make a user see "not sent" for a code that arrives. The caller treats any non-200 as "not sent" and lets the
user request a new code, which supersedes the old one.

Bruno `notification-service/20`–`25` and `npm run test:int` (`otp-email.int-spec.ts`) check it against MailHog.

### OTP SMS endpoint (Phase 2, D141, #879)

`POST /internal/v1/notifications/otp-sms` (`golden-flow-api.yaml` `sendOtpSms`, design §2.3): user-service sends the
phone codes. Same rules and answers as the OTP email endpoint (service auth, idempotent by `requestId`, `200` only
once the provider accepted, the code never stored or logged), with its own error codes:
`502 OTP_SMS_PROVIDER_FAILED` and `503 OTP_SMS_IN_PROGRESS`.

| `purpose` | The code confirms | `notification_type` | `template_version` |
| --- | --- | --- | --- |
| `VERIFY_PHONE` | the phone given when the profile is completed | `VERIFY_PHONE_OTP` | `otp-sms-verify-phone/v1` |
| `RECOVER_ACCOUNT` | an account recovery by the verified phone, when the email is lost | `RECOVER_ACCOUNT_OTP` | `otp-sms-recover-account/v1` |

The row has `channel = SMS` and the number (`84…`, no `+`) in `recipient_email`, which is part of the dedup key.

The SMS port has two adapters, chosen by `SMS_ADAPTER`:

- `mailhog` (default: dev, CI, rehearsals): the text is mailed to `<number>@sms.local` with the subject `SMS`, so
  MailHog shows mails and SMS side by side.
- `mocean` (demo day): only the numbers in `SMS_REAL_NUMBERS` go to MoceanAPI (`POST /rest/2/sms`, bearer
  `MOCEAN_API_TOKEN`, form-urlencoded); every other number still goes to MailHog, so the seed's made-up numbers do
  not burn the trial credit. Accepted = `status 0` with a `msgid`, kept as `provider_message_id`; the call gives
  up after 4 s. A trial account replaces the text with Mocean's own template and keeps only the code.

### In-app notifications and email preferences (Phase 2, D147, design §11)

Every command that sends an email of an allowed type (`IN_APP_TYPES`, §11.2) also writes one `in_app_notification`
row per recipient with a `userId`, in the same transaction as the `notification_logs` row it claims. The bell does
not depend on the email: the row is written whether the email is sent, fails, or is skipped. A replay writes no
second row (unique `(event_id, recipient_user_id, notification_type)`) and pushes nothing. `contractId` and
`milestoneId` come from the command, and `created_at` is its envelope `occurredAt` (§11.3): after an outage the
bell shows when it happened, in that order, not when it was consumed. OTPs, staff/operator alerts and mails to
people without an account never reach the bell.

Email preferences are per user, in four groups (`contract`, `delivery`, `dispute`, `money`, all on by default).
An email of a group the recipient switched off is not sent: its log row is `SKIPPED_BY_PREFERENCE`, final, and
never retried, even if the group is switched back on later. Always sent whatever the preferences (§11.4): OTPs,
legal and evidence mails, mails with a deadline, and every type outside the four groups.

| Route | operationId |
| --- | --- |
| `GET /api/v1/notifications/mine?unread=&page=&size=` | `listMyNotifications` (newest first, with `unreadCount`) |
| `POST /api/v1/notifications/mine/read` | `markMyNotificationsRead` (`204`; no `notificationIds` = all; ids of other users are ignored) |
| `GET` / `PUT /api/v1/notifications/preferences` | `getMyNotificationPreferences` / `updateMyNotificationPreferences` (`Idempotency-Key` required) |
| `GET /ws/v1/notifications` | `subscribeNotificationPushes`: push only, same port |

The API gateway (#906) routes these. The caller is `X-User-Id`, trusted only with the right `X-Gateway-Secret`:
without it the answer is `401`. After the in-app row commits, every open socket of the recipient gets
`{kind: "NOTIFICATION", notificationId, type, contractId, milestoneId, createdAt, unreadCount}`. After a mark-read,
the caller's sockets get `{kind: "UNREAD_COUNT", unreadCount}`. The broker is in memory, so only one instance is
supported. Pushes are not guaranteed and not replayed: a client that reconnects calls `listMyNotifications`. A
client frame closes the socket (`1008`).

contract-service's three D147 commands (`notification.contract_offer_received_requested`,
`notification.contract_signature_recorded_requested`, `notification.contract_activated_requested`, #909) have
Vietnamese templates (`contract-offer-received/v1`, `contract-terms-revised/v1`, `contract-signature-recorded/v1`,
`contract-activated/v1`).

The table `notification_logs` comes from `db/migration/V1__create_notification_logs.sql`, a byte-for-byte copy of
the Java service's Flyway V1 (same checksum), then
`db/migration/V2__notification_logs_recipient_type_dedup.sql` (#115), which is additive: it adds the delivery
identity and metadata columns, backfills every Phase 1 row to `recipient_email = legacy:{user_id}`, and replaces
`uq_event_user` with `uq_event_recipient_type (event_id, recipient_email, notification_type)`. The app does not
run migrations; the compose service `notification-migrate` (`flyway/flyway:10.10.0`) does, before the app starts.
Every row the service writes names its `template_version` (each `NotificationKind` carries one), so after V2 the
column default `p1-unknown` only ever means "row written before V2". V3 (D147) adds `in_app_notification` and
`notification_preference`, and widens `status` to `VARCHAR(30)` for `SKIPPED_BY_PREFERENCE`.

`provider_message_id` is written with `sent_at`, for every email including the OTP one: the log keeps the
provider's id and the sent time (design §8), which is what traces a delivery at the provider later, and what
matches a bounce — it quotes the Message-ID of the mail it answers — back to the row that sent it. It is evidence,
never a key: an email the mail server accepted is `SENT` whether or not the server named an id, so a missing one
stays `NULL` and nothing fails. An id wider than the column (`VARCHAR(255)`) is stored as `NULL` rather than
truncated or passed on to fail — by the time it is written the email has already gone out, and an `UPDATE` the
server refused would leave the row `PENDING` and send that email a second time after the claim lease.

> **V2 is one-way for the Java service.** Once V2 has run, the Java `notification-service` can no longer write to
> this database: it inserts without `recipient_email`/`notification_type`, so a second recipient of the same event
> collides on the new unique key. Cut over before migrating.

> **Never run this service and the Java `notification-service` at the same time.** They use the same queues and the
> same database; two consumers on one queue split the messages between them. Stop the Java container first.

## Environment

Same names and defaults as the Java service (`application.yml`), plus `RABBITMQ_PORT` and `MAIL_FROM`. A missing
variable takes its default. An empty value, or a port that is not an integer from 1 to 65535, stops the service at
startup with a list of every invalid variable. `.env` files are not read.

| Variable | Default |
| --- | --- |
| `DB_HOST` / `DB_PORT` / `DB_NAME` | `localhost` / `3311` / `notification_db` |
| `DB_USERNAME` / `DB_PASSWORD` | `root` / `password` |
| `RABBITMQ_HOST` / `RABBITMQ_PORT` | `localhost` / `5672` |
| `RABBITMQ_USERNAME` / `RABBITMQ_PASSWORD` | `guest` / `guest` |
| `MAIL_HOST` / `MAIL_PORT` | `localhost` / `1025` |
| `MAIL_FROM` | `noreply@agricontract.com`; with a login, an address that login may send from |
| `MAIL_USER` / `MAIL_PASSWORD` | none = no login (MailHog). Set together, or the service refuses to start; TLS is then required (STARTTLS, port 587). The password is a secret, never logged |
| `MAIL_SECURE` | `false`; `true` = TLS from the first byte (port 465) |
| `SERVER_PORT` | `8085` |
| `SERVICE_INTERNAL_SECRET` | none, required: the `X-Internal-Secret` of the internal routes; compose requires it in `.env` |
| `WEB_APP_URL` | `http://localhost:5173`: the web app the organisation emails link to (trailing slash dropped; must be http or https). Compose: same |
| `SMS_ADAPTER` | `mailhog`; `mocean` sends `SMS_REAL_NUMBERS` through MoceanAPI (OTP SMS endpoint above) |
| `SMS_REAL_NUMBERS` | empty: comma-separated numbers like `84912345678`; others still go to MailHog |
| `SMS_MAIL_HOST` / `SMS_MAIL_PORT` | `localhost` / `1025`: the MailHog of the SMS, without a login, also when `MAIL_HOST` is a real provider. Compose: `mailhog` |
| `MOCEAN_API_TOKEN` / `MOCEAN_FROM` / `MOCEAN_API_URL` | none (required when `SMS_ADAPTER=mocean`; a secret, never logged) / `AgriContract` / `https://rest.moceanapi.com/rest/2/sms` |

| `GATEWAY_INTERNAL_SECRET` | none, required: the `X-Gateway-Secret` of `/api/v1/notifications/**` and `/ws/v1/notifications` |
| `OPERATOR_EMAIL` | none: unset or blank is allowed, and the Operator alerts are then dead-lettered; a value that is not an address stops the startup. Compose: `operator@agricontract.local` |

## Run with compose

From `backend/`. compose needs the two secrets set to any value, even for these services (on PowerShell, set
`$env:GATEWAY_INTERNAL_SECRET` and `$env:SERVICE_INTERNAL_SECRET` first).

```bash
GATEWAY_INTERNAL_SECRET=local-dev SERVICE_INTERNAL_SECRET=local-dev \
  docker compose up -d --build notification-migrate notification-service mailhog
docker compose ps notification-service     # becomes (healthy) once /actuator/health returns 200
```

`notification-migrate` runs Flyway once and exits; `notification-service` starts only if it succeeded, and
`docker compose logs notification-migrate` shows why it did not. Rerunning it is safe: an up-to-date schema is a
no-op.

- **First run: the `notification_db_data` volume must be empty, or come from the Java service** (which recorded V1
  in `flyway_schema_history`). A volume that has `notification_logs` without `flyway_schema_history` makes Flyway
  stop with `Found non-empty schema(s) ... but no schema history table`. Remove that volume
  (`docker compose rm -sf notification-db && docker volume rm backend_notification_db_data`), which deletes its
  data.
- The image is built from `notification-service/Dockerfile` with build context `backend/`, so
  `shared/node-eventing` is built inside the image; nothing needs to be built on the host.
- **Do not run it next to the Java service.** If you start the Java image by hand (for the M4 parity run), stop
  this one first: `docker compose stop notification-service`.

## Run locally

Requires Node >= 22.12 and a built `@agricontract/eventing`. The database schema must already exist (run
`notification-migrate` once, see above).

```bash
# 1. Infrastructure from the backend compose (run in backend/).
#    compose needs these two secrets set to any value, even for these services.
GATEWAY_INTERNAL_SECRET=local-dev SERVICE_INTERNAL_SECRET=local-dev \
  docker compose up -d rabbitmq notification-db mailhog
docker compose stop notification-service   # the compose container would consume the same queues

# 2. Shared eventing package, then this service.
cd shared/node-eventing && npm ci && npm run build
cd ../../notification-service && npm ci
GATEWAY_INTERNAL_SECRET=local-dev SERVICE_INTERNAL_SECRET=local-dev \
  npm run start   # other defaults match the ports compose exposes
```

On Windows PowerShell set the two variables first (`$env:GATEWAY_INTERNAL_SECRET='local-dev'`, same for
`SERVICE_INTERNAL_SECRET`), then run the same commands.

Startup fails if MySQL is unreachable. RabbitMQ may be down: the service starts anyway, retries in the background
(1s, 2s, 4s ... up to 30s) and declares the topology once connected; `/actuator/health` returns 503 meanwhile.

```bash
curl -i http://localhost:8085/actuator/health
# 200 {"status":"UP","components":{"db":{"status":"UP"},"rabbit":{"status":"UP"}}}
```

Unlike Spring Boot's actuator, health does not check SMTP.

## Scripts

| Script | Use |
| --- | --- |
| `npm run build` | Compile to `dist/` |
| `npm run start` / `start:dev` | Run (watch mode for `start:dev`) |
| `npm test` | Unit tests (Jest) |
| `npm run lint` | ESLint + Prettier, fixing what it can |
| `npm run lint:check` | Same without `--fix`, for CI |
| `npm run test:int` | Integration tests against the compose MySQL (`DB_*` env, table `notification_logs` must exist) and, for the OTP endpoint, MailHog (`MAIL_HOST`/`MAIL_PORT`, API at `MAILHOG_API_URL`, default `http://localhost:8025`) |

## Golden email fixtures

Subjects, bodies and recipient order must stay identical to the Java service. `test/fixtures/java-templates.json`
holds the templates of the Java `ProcessNotificationUseCaseImpl`, frozen from the Java service at tag
`notification-java-final`; `src/application/use-cases.spec.ts` checks every use case against it. The Java source
is gone, so the fixture is not regenerated: change it only together with an intended change to an email.

## Code layout

`src/application` is plain TypeScript (no Nest imports): one `Notify<Event>UseCase` per queue with
`execute(command)`, the shared `NotificationSender`, the ports and their errors. `NotificationModule` builds these
classes with factories from the `EMAIL_PORT`, `NOTIFICATION_LOG_REPOSITORY` and `NOTIFICATION_SETTINGS` tokens;
`src/infrastructure` holds the Nest/amqplib/mysql2/nodemailer adapters.

The Phase 2 commands follow that split too, with their own pair of files per layer so the Phase 1 parity code stays
untouched: `notification-command-kinds.ts` (the kind and template version of each command) and
`src/infrastructure/messaging/notification-command.parsers.ts` + `command-routes.ts` (envelope validation and the
command routing table), beside `phase1-notification-kinds.ts`, `legacy-payload.parsers.ts` and `legacy-routes.ts`.
`NotificationEventConsumer` merges both tables into one `Record` over every routing key of `TOPOLOGY`, so a queue
left without a route is a compile error.

The OTP endpoint follows the same split: `src/application/otp` (request validation, template,
`SendOtpEmailUseCase`), `src/infrastructure/http` (controller, `X-Internal-Secret` guard, error envelope filter,
body reader), wired by `OtpEmailModule` with its own short-timeout `OTP_EMAIL_PORT`. The app runs without Nest's
body parser (`src/app.options.ts`), so a malformed body never ends up in an error message or a log line.

Bruno uses `service_internal_secret: local-dev` from `bruno/environments/local.bru`, matching the compose examples
above; override it with `--env-var service_internal_secret=...` if your `.env` differs.

## Why Jest has its own tsconfig

`@agricontract/eventing` is ESM-only. At runtime the CommonJS app loads it through Node's `require(esm)`
(Node >= 22.12). Jest uses its own module loader, does not support that on Node 22, and treats every `.js` file in a
`"type": "module"` package as ESM before transforming it. So in Jest only:

- `moduleNameMapper` points `@agricontract/eventing` at the package's TypeScript source, and strips the `.js`
  suffix from its relative imports;
- `tsconfig.spec.json` compiles specs and that source to CommonJS (`module: commonjs`).

Tests therefore run against `shared/node-eventing/src`, the app against its built `dist`.
`src/infrastructure/eventing.smoke.spec.ts` fails if this setup breaks.
