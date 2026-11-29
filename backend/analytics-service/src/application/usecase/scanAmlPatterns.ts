import { randomUUID } from 'node:crypto';
import { createEnvelope, type TransactionRunner } from '@agricontract/eventing';
import { scanWindow, sortedContractIds, type ScanWindow } from '../../domain/amlPattern';
import type { AmlClusterReader, EventOutbox, ReportedPatternStore } from '../port';

export const STRUCTURING_PATTERN_DETECTED = 'analytics.structuring_pattern_detected';
export const ANALYTICS_PRODUCER = 'analytics-service';

export interface ScanAmlPatternsDeps<Tx> {
  transactions: TransactionRunner<Tx>;
  clusters: AmlClusterReader<Tx>;
  reported: ReportedPatternStore<Tx>;
  outbox: EventOutbox<Tx>;
  newId?: () => string;
}

export interface ScanResult {
  window: ScanWindow;
  /** Clusters the window has now, reported before or not. */
  clusters: number;
  /** Clusters reported by this run (one event each). */
  published: number;
}

/**
 * Use case "scan for structuring" (design §3.5): find buyer-seller pairs with at least 5 contracts of
 * [475, 500) million VND settled in the last 90 days, and report them with analytics.structuring_pattern_detected.
 * A cluster is reported only when it holds a contract no earlier report of the pair had (D106): the window slides
 * every day, so a cluster that only lost old contracts is the same case and must not reach the authority again.
 * It only detects and signals: reputation-service and bank-service decide what to do. One transaction per run:
 * the reported contracts and the outbox row are written together, so a crash never publishes a pattern without
 * remembering it, nor remembers one that was never published.
 */
export class ScanAmlPatterns<Tx> {
  constructor(private readonly deps: ScanAmlPatternsDeps<Tx>) {}

  async run(scanAt: Date): Promise<ScanResult> {
    const { transactions, clusters, reported, outbox } = this.deps;
    const newId = this.deps.newId ?? randomUUID;
    const window = scanWindow(scanAt);
    return transactions.inTransaction(async (tx) => {
      const found = await clusters.findNearThresholdClusters(tx, window);
      let published = 0;
      for (const cluster of found) {
        const contractIds = sortedContractIds(cluster);
        const patternId = newId();
        const envelope = createEnvelope({
          eventId: newId(),
          eventType: STRUCTURING_PATTERN_DETECTED,
          producer: ANALYTICS_PRODUCER,
          aggregateId: patternId,
          occurredAt: scanAt,
          payload: {
            buyerId: cluster.buyerId,
            sellerId: cluster.sellerId,
            contractIds,
            nearThresholdCount: contractIds.length,
            windowStart: window.start.toISOString(),
            windowEnd: window.end.toISOString(),
            detectedAt: scanAt.toISOString(),
          },
        });
        const isNew = await reported.recordIfNew(tx, {
          patternId,
          buyerId: cluster.buyerId,
          sellerId: cluster.sellerId,
          contractIds,
          nearThresholdCount: contractIds.length,
          window,
          eventId: envelope.eventId,
          detectedAt: scanAt,
        });
        if (!isNew) continue;
        await outbox.enqueue(tx, envelope);
        published += 1;
      }
      return { window, clusters: found.length, published };
    });
  }
}
