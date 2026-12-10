import type { PriceQuote } from './priceQuote';

/** A row to append to price_history together with its idempotency identity. */
export interface NewPriceRow {
  quote: PriceQuote;
  idempotencyKey: string;
  requestHash: string;
  /** Stable hash for a VNSAT row (source/province/item/captured date); null for operator entries. */
  sourceIdentity?: string | null;
}

/** One chart point: the latest ingested price of one Vietnam calendar day. */
export interface DailyPrice {
  date: string;
  price: string;
}

/** A row of price_ingestion_failure. */
export interface IngestionFailure {
  id: string;
  commodity: string;
  failureReason: string;
  /** ISO-8601 UTC. */
  detectedAt: string;
}

export interface StoredManualPrice {
  quote: PriceQuote;
  requestHash: string;
}

/**
 * price_history is append-only: this port deliberately has no update/delete.
 */
export interface PriceHistoryRepository {
  /** Inserts the row. Throws DuplicateIdempotencyKeyError if (recordedBy, idempotencyKey) already exists. */
  append(row: NewPriceRow): Promise<void>;
  /**
   * Appends a scraped batch in ONE transaction (design §4): either every new row commits or none does.
   * A row whose sourceIdentity is already stored is skipped. Returns the quotes that were inserted.
   */
  appendScrapedBatch(rows: NewPriceRow[]): Promise<PriceQuote[]>;
  findByIdempotencyKey(recordedBy: string, idempotencyKey: string): Promise<StoredManualPrice | undefined>;
  /** The latest quote; with `onOrBefore` (YYYY-MM-DD), the latest captured on or before that date. */
  findLatest(commodity: string, provinceSlug: string, itemSlug?: string, onOrBefore?: string): Promise<PriceQuote | undefined>;
  /** One point per captured day from `fromDate` on (the latest ingested of that day), oldest first. */
  dailyPrices(commodity: string, provinceSlug: string, itemSlug: string, fromDate: string): Promise<DailyPrice[]>;
  /** The latest quote of every (province, item) series. */
  latestPerSeries(commodity: string): Promise<PriceQuote[]>;
  /** price_ingestion_failure, newest first. */
  listIngestionFailures(page: number, size: number): Promise<{ content: IngestionFailure[]; totalElements: number }>;
  listItems(commodity: string, provinceSlug: string): Promise<Array<{ itemName: string; itemSlug: string }>>;
  recordIngestionFailure?(commodity: string, reason: string): Promise<void>;
}

export class DuplicateIdempotencyKeyError extends Error {
  constructor() {
    super('Idempotency-Key already used by this actor');
    this.name = 'DuplicateIdempotencyKeyError';
  }
}
