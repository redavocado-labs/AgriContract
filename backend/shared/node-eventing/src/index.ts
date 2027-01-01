export {
  ENVELOPE_FIELDS,
  ENVELOPE_REQUIRED_FIELDS,
  EVENT_TYPE_PATTERN,
  SUBJECT_TYPES,
  assertValidEnvelope,
  createEnvelope,
  deriveEnvelope,
  parseEnvelope,
  validateEnvelope,
} from './envelope.js';
export type {
  CreateEnvelopeInput,
  DeriveEnvelopeInput,
  EventEnvelope,
  EventSubject,
  JsonObject,
  SubjectType,
  ValidationResult,
} from './envelope.js';
export {
  correlationHeaders,
  correlationMiddleware,
  currentCorrelationId,
  requestCorrelationId,
  runWithCorrelationId,
} from './correlation.js';
export { InvalidEnvelopeError, NonRetryableError, isNonRetryable } from './errors.js';
export { Outbox, OutboxPoller, toPublishMessage } from './outbox.js';
export type { OutboxPollerOptions, PollResult } from './outbox.js';
export { IdempotentConsumer } from './dedupe.js';
export type { EventHandler, HandleOutcome, IdempotentConsumerOptions } from './dedupe.js';
export { AmqpConfirmPublisher, consumeEvents, handleDelivery } from './amqp.js';
export type {
  AmqpChannelLike,
  AmqpConfirmChannelLike,
  AmqpMessageLike,
  ConsumeOptions,
  DeliveryOutcome,
  DeliveryResult,
  MessageConsumer,
} from './amqp.js';
export {
  MysqlOutboxStore,
  MysqlProcessedEventStore,
  MysqlTransactionRunner,
  isDuplicateKey,
} from './mysql.js';
export type { MysqlConnectionLike, MysqlPoolLike } from './mysql.js';
export { DeadLetterError, DeadLetters } from './dead-letter.js';
export type { DeadLetterPage, DeadLetterView, StoredDeadLetter } from './dead-letter.js';
export { DeadLetterApi } from './dead-letter-api.js';
export type { DeadLetterRequest } from './dead-letter-api.js';
export {
  ORIGINAL_ROUTING_KEY_HEADER,
  STAFF_ACCOUNT_CHANGED,
  USER_EXCHANGE,
  resendDeadLetter,
  startDeadLetterIntake,
} from './dead-letter-amqp.js';
export { MysqlDeadLetterStore } from './dead-letter-mysql.js';
export { consoleLogger } from './ports.js';
export type {
  EventPublisher,
  Logger,
  OutboxRow,
  OutboxStore,
  ProcessedEventStore,
  PublishMessage,
  TransactionRunner,
} from './ports.js';
