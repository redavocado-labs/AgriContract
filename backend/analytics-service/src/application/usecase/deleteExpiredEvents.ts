import type { IngestedEventRetention, TransactionRunner } from '../port';

export interface DeleteExpiredEventsDeps<Tx> {
  transactions: TransactionRunner<Tx>;
  events: IngestedEventRetention<Tx>;
  retentionYears: number;
  batchSize?: number;
}

/**
 * Use case "forget old raw events" (data-governance §8): analytics_ingested_event keeps buyerId, sellerId, prices and
 * quantities, so a row goes once it was ingested more than retentionYears ago. The facts and dimensions built from it
 * stay, and so does the idempotency log: a late redelivery of a deleted event is still recognised. One transaction
 * per batch, so ingestion never waits for a long delete and a crash loses at most the batch in progress.
 */
export class DeleteExpiredEvents<Tx> {
  constructor(private readonly deps: DeleteExpiredEventsDeps<Tx>) {}

  async run(now: Date): Promise<{ receivedBefore: Date; deleted: number }> {
    const { transactions, events, retentionYears, batchSize = 1000 } = this.deps;
    const receivedBefore = new Date(now);
    receivedBefore.setUTCFullYear(receivedBefore.getUTCFullYear() - retentionYears);
    let deleted = 0;
    let batch: number;
    do {
      batch = await transactions.inTransaction((tx) => events.deleteReceivedBefore(tx, receivedBefore, batchSize));
      deleted += batch;
    } while (batch === batchSize);
    return { receivedBefore, deleted };
  }
}
