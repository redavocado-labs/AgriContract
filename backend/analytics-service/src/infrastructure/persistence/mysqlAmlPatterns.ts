import {
  createEnvelope,
  isDuplicateKey,
  MysqlOutboxStore,
  Outbox,
  type EventEnvelope,
  type MysqlConnectionLike,
} from '@agricontract/eventing';
import type {
  AmlClusterReader,
  EventOutbox,
  OutboxEvent,
  ReportedPattern,
  ReportedPatternStore,
} from '../../application/port';
import { ANALYTICS_PRODUCER } from '../../application/usecase/scanAmlPatterns';
import { AML_SCAN, type NearThresholdCluster, type ScanWindow } from '../../domain/amlPattern';
import { toMysqlDateTime } from './ingestedEventStore';

interface ClusterRow {
  buyer_id: string;
  seller_id: string;
  contract_ids: unknown;
}

/**
 * The query of design §3.5: dim_contract JOIN fact_contract_settlement, no extra column on the fact. The window
 * is half-open [start, end) and the band [bandFrom, bandTo), both bound as parameters.
 */
export class MysqlAmlClusterReader implements AmlClusterReader<MysqlConnectionLike> {
  async findNearThresholdClusters(tx: MysqlConnectionLike, window: ScanWindow): Promise<NearThresholdCluster[]> {
    const [rows] = await tx.query(
      `SELECT dc.buyer_id, dc.seller_id, JSON_ARRAYAGG(fcs.contract_id) AS contract_ids
       FROM fact_contract_settlement fcs
       JOIN dim_contract dc ON dc.contract_id = fcs.contract_id
       WHERE fcs.settled_at >= ? AND fcs.settled_at < ?
         AND dc.total_amount >= ? AND dc.total_amount < ?
       GROUP BY dc.buyer_id, dc.seller_id
       HAVING COUNT(*) >= ?
       ORDER BY dc.buyer_id, dc.seller_id`,
      [toMysqlDateTime(window.start), toMysqlDateTime(window.end), AML_SCAN.bandFrom, AML_SCAN.bandTo, AML_SCAN.minCount],
    );
    return (rows as ClusterRow[]).map((r) => ({
      buyerId: r.buyer_id,
      sellerId: r.seller_id,
      // mysql2 returns JSON columns parsed; other drivers may return the JSON text.
      contractIds: (typeof r.contract_ids === 'string' ? JSON.parse(r.contract_ids) : r.contract_ids) as string[],
    }));
  }
}

/**
 * aml_reported_contract decides what is new (D106): each contract of the cluster is inserted under the primary key
 * (buyer_id, seller_id, contract_id), and the report is recorded only when at least one of them was not there yet.
 * A second instance scanning at once waits on the first one's uncommitted rows and then hits the key. Inserting in
 * sorted order makes both lock the rows in the same order, so they never deadlock.
 */
export class MysqlReportedPatternStore implements ReportedPatternStore<MysqlConnectionLike> {
  async recordIfNew(tx: MysqlConnectionLike, p: ReportedPattern): Promise<boolean> {
    let added = 0;
    for (const contractId of [...new Set(p.contractIds)].sort()) {
      try {
        await tx.query(
          `INSERT INTO aml_reported_contract (buyer_id, seller_id, contract_id, pattern_id) VALUES (?, ?, ?, ?)`,
          [p.buyerId, p.sellerId, contractId, p.patternId],
        );
        added += 1;
      } catch (err) {
        if (!isDuplicateKey(err)) throw err;
      }
    }
    if (added === 0) return false;
    await tx.query(
      `INSERT INTO aml_reported_pattern
         (pattern_id, buyer_id, seller_id, near_threshold_count, window_start, window_end, event_id, detected_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
      [
        p.patternId,
        p.buyerId,
        p.sellerId,
        p.nearThresholdCount,
        toMysqlDateTime(p.window.start),
        toMysqlDateTime(p.window.end),
        p.eventId,
        toMysqlDateTime(p.detectedAt),
      ],
    );
    return true;
  }
}

/** event_outbox of @agricontract/eventing (V5), published by the OutboxPoller. */
export class MysqlEventOutbox implements EventOutbox<MysqlConnectionLike> {
  private readonly outbox = new Outbox(new MysqlOutboxStore());

  enqueue(tx: MysqlConnectionLike, event: OutboxEvent): Promise<void> {
    return this.outbox.enqueue(tx, outboxEnvelope(event));
  }
}

/** The envelope of an event the scan reported: the use case chose its eventId, analytics-service is the producer. */
export function outboxEnvelope(event: OutboxEvent): EventEnvelope {
  return createEnvelope({ ...event, producer: ANALYTICS_PRODUCER });
}
