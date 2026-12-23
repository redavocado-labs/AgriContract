import type { NearThresholdCluster, ScanWindow } from '../domain/amlPattern';
import type {
  ContractDimension,
  ContractSettlementFact,
  ContractTerminationFact,
  MilestoneFact,
} from '../domain/projections';
import type { ForceMajeureCount, MilestoneTotals, SettledCount, TerminationCount } from '../domain/reports';

/**
 * What the ingest use case needs from the outside, and what it receives. The messaging adapter validates
 * the RabbitMQ message and maps it to an IngestEventCommand, so nothing in application/ sees a raw
 * broker payload (rules §3, §4B).
 */

/** A canonical event that already passed envelope and payload validation at the messaging boundary. */
export interface IngestEventCommand {
  eventId: string;
  eventType: string;
  eventVersion: number;
  producer: string;
  aggregateId: string;
  occurredAt: Date;
  correlationId: string | null;
  causationId: string | null;
  /** Validated payload; contact PII (recipient e-mail addresses) is removed before this point. */
  payload: Readonly<Record<string, unknown>>;
}

/**
 * Durable landing table for every ingested event (analytics_ingested_event). Written inside the same
 * DB transaction as the idempotency-log row, so an event is either fully ingested or not at all.
 */
export interface IngestedEventStore<Tx> {
  record(tx: Tx, command: IngestEventCommand): Promise<void>;
}

/** Ageing out of analytics_ingested_event (data-governance §8). */
export interface IngestedEventRetention<Tx> {
  /** Deletes up to `limit` events ingested before that instant, oldest first. Returns how many went. */
  deleteReceivedBefore(tx: Tx, before: Date, limit: number): Promise<number>;
}

/**
 * Projection work for one event type (fact and dimension tables). Runs in the same transaction as the
 * ingest write. Registered by #133 and #148; event types without a handler are still ingested.
 */
export interface ProjectionHandler<Tx> {
  readonly eventType: string;
  apply(command: IngestEventCommand, tx: Tx): Promise<void>;
}

/** dim_contract (design §2.1). */
export interface ContractDimensionRepository<Tx> {
  /** Insert, or overwrite the row with the same contract_id. */
  upsert(tx: Tx, contract: ContractDimension): Promise<void>;
}

/** fact_milestone_performance and its pending_force_majeure_flag staging table (design §2.2, §2.4). */
export interface MilestoneFactRepository<Tx> {
  /**
   * Serialize every projection that touches this milestone until the transaction ends. Must be the first
   * call of a handler: a settlement and a force-majeure approval of the same milestone can be consumed in
   * parallel, and each one's decision depends on what the other has (or has not yet) committed.
   */
  lockMilestone(tx: Tx, milestoneId: string): Promise<void>;
  /** Insert the fact unless the milestone already has one. Returns true when a row was written. */
  insertIfAbsent(tx: Tx, fact: MilestoneFact): Promise<boolean>;
  /** Set has_force_majeure on the milestone's fact row. Returns false when there is no such row yet. */
  markForceMajeure(tx: Tx, milestoneId: string): Promise<boolean>;
  /** Remember a force-majeure approval for a milestone that has no fact row yet (idempotent). */
  addPendingForceMajeure(tx: Tx, milestoneId: string, flaggedAt: Date): Promise<void>;
  hasPendingForceMajeure(tx: Tx, milestoneId: string): Promise<boolean>;
  deletePendingForceMajeure(tx: Tx, milestoneId: string): Promise<void>;
}

/** fact_contract_termination and fact_contract_settlement (design §2.2, §3.3). */
export interface ContractOutcomeFactRepository<Tx> {
  /** Insert unless the contract already has a termination fact. Returns true when a row was written. */
  insertTerminationIfAbsent(tx: Tx, fact: ContractTerminationFact): Promise<boolean>;
  /** Insert unless the contract already has a settlement fact. Returns true when a row was written. */
  insertSettlementIfAbsent(tx: Tx, fact: ContractSettlementFact): Promise<boolean>;
}

/**
 * Read side of the three Admin reports (design §4, D103): grouped counts and sums straight from the fact
 * tables, nothing cached. Periods are half-open UTC ranges [from, to).
 */
export interface ReportReader {
  settledByCommodity(from: Date, to: Date): Promise<SettledCount[]>;
  terminationCounts(from: Date, to: Date): Promise<TerminationCount[]>;
  milestoneTotals(from: Date, to: Date): Promise<MilestoneTotals>;
  forceMajeureCounts(from: Date, to: Date): Promise<ForceMajeureCount[]>;
}

/** Reads dim_contract + fact_contract_settlement for AmlPatternScanJob (design §3.5). */
export interface AmlClusterReader<Tx> {
  /** Pairs with at least `minCount` contracts in [bandFrom, bandTo) settled in [window.start, window.end). */
  findNearThresholdClusters(tx: Tx, window: ScanWindow): Promise<NearThresholdCluster[]>;
}

/** A pattern AmlPatternScanJob reported: a row of aml_reported_pattern plus its contracts in aml_reported_contract. */
export interface ReportedPattern {
  patternId: string;
  buyerId: string;
  sellerId: string;
  /** The whole cluster the event carries, sorted and without repeats. */
  contractIds: readonly string[];
  nearThresholdCount: number;
  window: ScanWindow;
  eventId: string;
  detectedAt: Date;
}

/** aml_reported_pattern + aml_reported_contract: remembers which contracts of each pair were already reported. */
export interface ReportedPatternStore<Tx> {
  /**
   * Records the report when the cluster holds at least one contract never part of an earlier report of the pair
   * (D106) and returns true. Otherwise (the same cluster again, or one that only shrank) records nothing and
   * returns false.
   */
  recordIfNew(tx: Tx, pattern: ReportedPattern): Promise<boolean>;
}

/** Runs work in one DB transaction: commit on success, rollback on throw. */
export interface TransactionRunner<Tx> {
  inTransaction<T>(work: (tx: Tx) => Promise<T>): Promise<T>;
}

/** An event a use case reports; the outbox adapter wraps it in the envelope (#874). */
export interface OutboxEvent {
  eventId: string;
  eventType: string;
  aggregateId: string;
  occurredAt: Date;
  payload: Record<string, unknown>;
}

/** The transactional outbox: the event is published by the poller after the transaction commits. */
export interface EventOutbox<Tx> {
  enqueue(tx: Tx, event: OutboxEvent): Promise<void>;
}
