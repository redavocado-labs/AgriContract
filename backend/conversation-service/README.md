# conversation-service

Buyer–seller chat for **one RFQ** or **one contract** (D131, D151,
`docs/design/conversation-service-phase2-design.md`). The chat is not binding: every response carries
`bindingNotice: "Chỉ điều khoản trong hợp đồng có hiệu lực"`. Messages are kept as evidence: nobody edits or deletes them.

NestJS on Node 22, MySQL 8 (`conversation_db`), RabbitMQ through `@agricontract/eventing`. Port **8094**.

## Rules

| Rule | Where |
| --- | --- |
| Two kinds, kept apart (D151). An `RFQ` conversation is the chat before an offer: exactly one per (`rfqId`, seller organization), UNIQUE `uk_conversation_rfq_seller` on `rfq_key` (the `rfq_id` of RFQ rows only). If two requests open it at the same moment, both get back the one that was created. | `openRfqConversation`, `rfq.listing_introduced` |
| A `CONTRACT` conversation is the chat of exactly one contract, opened on every `contract.created`, whether or not the offer came from an RFQ conversation. Nothing is copied from the RFQ conversation; `rfqId` is kept as a reference only. | `contract.created` |
| The RFQ and listing owners are asked synchronously, never learnt from events (D150): rfq-service `getRfqSummaryInternal` (`buyerOrganizationId`) and product-service `getListingOwnerInternal`. No answer is `503` (fail-closed). | `openRfqConversation`, `LISTING_CARD` |
| An automatic introduction is visible only to the buyer (`sellerVisible = false`) until the buyer sends a first message. Until then the seller gets `404`, as if the conversation did not exist (D130). A conversation the buyer opens is visible to the seller from the start. | `ConversationUseCases.send` |
| Messages are insert-only: MySQL triggers refuse `UPDATE` and `DELETE`. Each message's `contentHash` is a SHA-256 over its content and the previous message's hash, so changing, inserting or removing a message breaks the chain (`firstBrokenSequence`). | `domain/message.ts`, V1 |
| Messages are sent only through REST, with an `Idempotency-Key`. The same key with the same body returns the same message; the same key with a different body is `409 IDEMPOTENCY_KEY_REUSED`. The websocket only pushes `{conversationId, messageId, sequence}`, and only after the transaction has committed. | `send`, `ConversationEventConsumer` |
| An `RFQ` conversation becomes `READ_ONLY` when its RFQ is `CLOSED`. A `CONTRACT` conversation becomes `READ_ONLY` when its contract is in a final state. | `domain/conversation.ts` |
| Membership is checked with user-service on every request (D132). Reads may use the 30 s cache. Writes always ask fresh and also need `TRADE`, a `VERIFIED` organization and no lock. | `access.ts`, `MembershipClient` |
| OPERATOR and ARBITRATOR can read the messages of a `CONTRACT` conversation only while its contract has an open dispute; an `RFQ` conversation never (`409 NO_OPEN_DISPUTE`). They must give a reason of 10–500 characters. contract-service is asked right before each read and refuses if it does not answer (fail-closed). The read is written to `staff_read_audit` before anything is returned. `listConversationsForStaff` returns metadata only (no `lastMessagePreview`) and needs neither a dispute nor an audit entry. | `StaffUseCases` |
| Every hour, each `CONTRACT` conversation with messages since its last anchor gets `conversation.chain_head_recorded` (its last `contentHash`) in `event_outbox`; the outbox poller publishes it on `agricontract.conversation` for audit-service (D151). `RFQ` conversations are never anchored. | `AnchorChainHeads`, `ChainHeadAnchorJob` |

## REST (supplementary-services-api.yaml)

The gateway routes these and adds `X-User-Id`, `X-User-Role` and `X-Gateway-Secret`. A request without the right secret gets `401`.

| Route | operationId |
| --- | --- |
| `GET /api/v1/conversations` | `listMyConversations` (`lastMessagePreview`: the first 120 characters of a text, otherwise the label the chat shows) |
| `POST /api/v1/conversations` | `openRfqConversation` (`201` when it creates one, `200` when it already exists) |
| `GET /api/v1/conversations/unread-count` | `countMyUnreadMessages` |
| `GET /api/v1/conversations/{id}` | `getConversation` (`rfqSummary` comes from rfq-service, `null` if rfq-service cannot be reached) |
| `GET /api/v1/conversations/{id}/messages` | `listConversationMessages` |
| `POST /api/v1/conversations/{id}/messages` | `sendConversationMessage` |
| `POST /api/v1/conversations/{id}/read` | `markConversationRead` (the read marker never moves back) |
| `GET /ws/v1/conversations` | `subscribeConversationPushes` (WebSocket; the client must never send on it, or the server closes it with `1008`) |
| `GET /api/v1/admin/conversations?contractId=` | `listConversationsForStaff` |
| `GET /api/v1/admin/conversations/{id}/messages?reason=` | `readConversationForDispute` |

Errors are `ErrorEnvelope`. The codes this service uses:
- `VALIDATION_ERROR`
- `ROLE_FORBIDDEN`
- `NOT_ORGANIZATION_MEMBER`, `MEMBER_SUSPENDED`
- `TRADE_PERMISSION_REQUIRED`, `ORGANIZATION_NOT_VERIFIED`, `ORGANIZATION_LOCKED`
- `NOT_RFQ_OWNER`, `LISTING_NOT_OWNED`
- `CONVERSATION_NOT_FOUND`, `LISTING_NOT_FOUND`, `CONVERSATION_READ_ONLY`
- `RFQ_NOT_OPEN`, `OWN_LISTING`
- `IDEMPOTENCY_KEY_REUSED`, `NO_OPEN_DISPUTE`
- `DEPENDENCY_UNAVAILABLE` (`503`)

## Events consumed

| Exchange | Routing keys |
| --- | --- |
| `agricontract.contracts` | `contract.created`, `.signed`, `.activated`, `.withdrawn`, `.terminated`, `.settled`, `.activation_failed`, `.terms_revised` |
| `agricontract.rfq` | `rfq.listing_introduced`, `rfq.updated`, `rfq.closed` |

- **Queues.** Each routing key gets a queue `conversation-svc.<key>`, dead-lettered to `agricontract.conversation.dlx`, with a DLQ `conversation-svc.<key>.dlq`. `DlqMonitor` warns every 5 minutes while dead letters wait for replay or park (`dead_letter`), or a DLQ has messages not stored there.
- **Dedup and order.** Events are deduplicated by `eventId` in `processed_event`, in the same transaction as the conversation changes. A late event never moves a contract back to an earlier state. A lifecycle event that arrives before its `contract.created` waits in `parked_contract_event`; `contract.created` opens the chat and applies what waits in the order of the envelopes' `occurredAt` (#985, #1090). `createdAt` of these messages is when they were written, that is when the chat opened, not when the event happened: it is part of the hashed message. `ParkedEventPurgeJob` drops what is still parked after 30 days.
- **System messages.** Each event writes the system message for it:
  - `OFFER_SENT`
  - `CONTRACT_SIGNED`
  - `CONTRACT_ACTIVATED`
  - `OFFER_WITHDRAWN`
  - `CONTRACT_TERMINATED`
  - `CONTRACT_SETTLED`
  - `TERMS_CHANGED`
  - `RFQ_UPDATED`

  `contract.activation_failed` writes `CONTRACT_TERMINATED`: contract-service publishes only that event when an activation fails. `contract.terminated` with `ACTIVATION_FAILURE` therefore writes none. `rfq.closed` writes no message; it makes the RFQ's conversations `READ_ONLY`.
- **Payload checks.** Parsers check only the fields they read, so a producer that starts sending a planned field does not dead-letter its events. An event that contradicts what the service knows, such as an introduction for another buyer, goes to the DLQ. A `contract.created` without the D132 organization ids does not: it is acked, logged as `CONTRACT_CHAT_SKIPPED_NO_ORGANIZATION`, and that contract gets no chat.

## Events published

| Exchange | Routing key | When |
| --- | --- | --- |
| `agricontract.conversation` | `conversation.chain_head_recorded` | hourly, per `CONTRACT` conversation with new messages (D151) |

Written to `event_outbox` with the anchor in one transaction, published after commit with publisher confirms.

## Environment

| Variable | Default |
| --- | --- |
| `SERVER_PORT` | `8094` |
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USERNAME` / `DB_PASSWORD` | `localhost` / `3319` / `conversation_db` / `root` / `password` |
| `RABBITMQ_HOST` / `RABBITMQ_PORT` / `RABBITMQ_USERNAME` / `RABBITMQ_PASSWORD` | `localhost` / `5672` / `guest` / `guest` |
| `GATEWAY_INTERNAL_SECRET` | required |
| `SERVICE_INTERNAL_SECRET` | required (`X-Internal-Secret` to user-service, contract-service, product-service and rfq-service) |
| `USER_SERVICE_URL` | `http://localhost:8081` |
| `CONTRACT_SERVICE_URL` | `http://localhost:8083` |
| `PRODUCT_SERVICE_URL` | `http://localhost:8082` |
| `RFQ_SERVICE_URL` | unset: `rfqSummary` stays `null` and `openRfqConversation` answers `503` |
| `MEMBERSHIP_CACHE_SECONDS` | `30` (0–300; applies to reads only) |

Compose runs `conversation-db` (port 3319), then `conversation-migrate` (Flyway applies `db/migration`), then `conversation-service`.

## Develop

```bash
npm ci
npm run arch      # #874 layer rules
npm test            # unit, HTTP, websocket and contract tests (contracts/** read from the repo)
npm run lint:check
npm run test:int    # real MySQL: compose conversation-db after conversation-migrate
```

## Known limitations

- The websocket broker is in memory, so only one instance is supported (design §7).
- A member removed from an organization keeps an already-open socket until it reconnects. The socket receives ids only, and every read goes through REST, which checks membership again.
- There is no contact filtering, no file sending and no "new message" email (design §7).
- Anchoring is hourly (design §7): a message rewritten before the next anchor of its conversation is not detected.
- `getListingOwnerInternal` and the D150 `buyerOrganizationId` of `getRfqSummaryInternal` are still planned on the producer side; until they ship, `openRfqConversation` and `LISTING_CARD` answer `503`.
