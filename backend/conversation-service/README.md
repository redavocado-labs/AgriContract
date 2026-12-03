# conversation-service

Buyer–seller chat for **one RFQ** or **one contract** (D131,
`docs/design/conversation-service-phase2-design.md`). The chat is not binding: every response carries
`bindingNotice: "Chỉ điều khoản trong hợp đồng có hiệu lực"`. Messages are kept as evidence: nobody edits or deletes them.

NestJS on Node 22, MySQL 8 (`conversation_db`), RabbitMQ through `@agricontract/eventing`. Port **8094**.

## Rules

| Rule | Where |
| --- | --- |
| There is exactly one conversation per (`rfqId`, seller organization): UNIQUE `uk_conversation_rfq_seller`. If two requests open the same conversation at the same moment, both get back the one that was created. | `openRfqConversation`, `rfq.listing_introduced` |
| An offer sent straight from the marketplace (`contract.created` without a `conversationId`) opens a `DIRECT_OFFER` conversation for that contract. | `contract.created` |
| An automatic introduction is visible only to the buyer (`sellerVisible = false`) until the buyer sends a first message. Until then the seller gets `404`, as if the conversation did not exist (D130). A conversation the buyer opens is visible to the seller from the start. | `ConversationUseCases.send` |
| Messages are insert-only: MySQL triggers refuse `UPDATE` and `DELETE`. Each message's `contentHash` is a SHA-256 over its content and the previous message's hash, so changing, inserting or removing a message breaks the chain (`firstBrokenSequence`). | `domain/message.ts`, V1 |
| Messages are sent only through REST, with an `Idempotency-Key`. The same key with the same body returns the same message; the same key with a different body is `409 IDEMPOTENCY_KEY_REUSED`. The websocket only pushes `{conversationId, messageId, sequence}`, and only after the transaction has committed. | `send`, `ConversationEventConsumer` |
| A conversation becomes `READ_ONLY` once every linked contract is in a final state and either it has no RFQ or its RFQ is `CLOSED`. A conversation with no contracts stays `OPEN` when its RFQ closes, because offers can still be sent from it (`closeRfq`). | `domain/conversation.ts` |
| Membership is checked with user-service on every request (D132). Reads may use the 30 s cache. Writes always ask fresh and also need `TRADE`, a `VERIFIED` organization and no lock. | `access.ts`, `MembershipClient` |
| OPERATOR and ARBITRATOR can read messages only while a linked contract has an open dispute, and must give a reason of 10–500 characters. contract-service is asked right before each read and refuses if it does not answer (fail-closed). The read is written to `staff_read_audit` before anything is returned. `listConversationsForStaff` returns metadata only and needs neither a dispute nor an audit entry. | `StaffUseCases` |

## REST (supplementary-services-api.yaml)

The gateway routes these and adds `X-User-Id`, `X-User-Role` and `X-Gateway-Secret`. A request without the right secret gets `401`.

| Route | operationId |
| --- | --- |
| `GET /api/v1/conversations` | `listMyConversations` |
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
- `CONVERSATION_NOT_FOUND`, `CONVERSATION_READ_ONLY`
- `RFQ_NOT_OPEN`, `OWN_LISTING`
- `IDEMPOTENCY_KEY_REUSED`, `NO_OPEN_DISPUTE`
- `DEPENDENCY_UNAVAILABLE` (`503`)

## Events consumed

| Exchange | Routing keys |
| --- | --- |
| `agricontract.contracts` | `contract.created`, `.signed`, `.activated`, `.withdrawn`, `.terminated`, `.settled`, `.activation_failed`, `.terms_revised` |
| `agricontract.rfq` | `rfq.listing_introduced`, `rfq.updated`, `rfq.closed` |

- **Queues.** Each routing key gets a queue `conversation-svc.<key>`, dead-lettered to `agricontract.conversation.dlx`, with a DLQ `conversation-svc.<key>.dlq`. `DlqMonitor` warns every 5 minutes while a DLQ has messages.
- **Dedup and order.** Events are deduplicated by `eventId` in `processed_event`, in the same transaction as the conversation changes. A late event never moves a contract back to an earlier state.
- **System messages.** Each event writes the system message for it:
  - `OFFER_SENT`
  - `CONTRACT_SIGNED`
  - `CONTRACT_ACTIVATED`
  - `OFFER_WITHDRAWN`
  - `CONTRACT_TERMINATED`
  - `CONTRACT_SETTLED`
  - `TERMS_CHANGED`
  - `RFQ_UPDATED`

  `contract.activation_failed` and `rfq.closed` write no message, because the contract has no message type for them. They only re-check the `READ_ONLY` rule.
- **Payload checks.** Parsers check only the fields they read, so a producer that starts sending a planned field does not dead-letter its events. An event that contradicts what the service knows goes to the DLQ. Examples:
  - an introduction for another buyer
  - a contract offered from an unknown conversation
  - a direct offer without the D132 organization ids

The service publishes no events. `event_outbox` is created with the shared eventing migration but is not used yet.

## Environment

| Variable | Default |
| --- | --- |
| `SERVER_PORT` | `8094` |
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USERNAME` / `DB_PASSWORD` | `localhost` / `3319` / `conversation_db` / `root` / `password` |
| `RABBITMQ_HOST` / `RABBITMQ_PORT` / `RABBITMQ_USERNAME` / `RABBITMQ_PASSWORD` | `localhost` / `5672` / `guest` / `guest` |
| `GATEWAY_INTERNAL_SECRET` | required |
| `SERVICE_INTERNAL_SECRET` | required (`X-Internal-Secret` to user-service and contract-service) |
| `USER_SERVICE_URL` | `http://localhost:8081` |
| `CONTRACT_SERVICE_URL` | `http://localhost:8083` |
| `RFQ_SERVICE_URL` | unset: `rfqSummary` stays `null` |
| `MEMBERSHIP_CACHE_SECONDS` | `30` (0–300; applies to reads only) |

Compose runs `conversation-db` (port 3319), then `conversation-migrate` (Flyway applies `db/migration`), then `conversation-service`.

## Develop

```bash
npm ci
npm test            # unit, HTTP, websocket and contract tests (contracts/** read from the repo)
npm run lint:check
npm run test:int    # real MySQL: compose conversation-db after conversation-migrate
```

## Known limitations

- The websocket broker is in memory, so only one instance is supported (design §7).
- A member removed from an organization keeps an already-open socket until it reconnects. The socket receives ids only, and every read goes through REST, which checks membership again.
- There is no contact filtering, no file sending and no "new message" email (design §7).
- The service learns RFQ owners and listing sellers only from events (`rfq_reference`, `listing_reference`), because the contract has no internal lookup for them. Until it has heard of an RFQ or a listing, `openRfqConversation` and `LISTING_CARD` answer `503` (raised on #840).
- Anchoring each conversation's chain head in audit-service (design §2.4) is not built: the contract defines no event for it.
