import { isDuplicateKey, MysqlOutboxStore, Outbox, type EventEnvelope, type MysqlConnectionLike } from '@agricontract/eventing';
import type { AmlClusterReader, EventOutbox, ReportedPattern, ReportedPatternStore } from '../../application/port';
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

/** aml_reported_pattern; UNIQUE (buyer_id, seller_id, pattern_key) decides what is new. */
export class MysqlReportedPatternStore implements ReportedPatternStore<MysqlConnectionLike> {
  async recordIfNew(tx: MysqlConnectionLike, p: ReportedPattern): Promise<boolean> {
    try {
      await tx.query(
        `INSERT INTO aml_reported_pattern
           (pattern_id, buyer_id, seller_id, pattern_key, near_threshold_count, window_start, window_end, event_id,
            detected_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
        [
          p.patternId,
          p.buyerId,
          p.sellerId,
          p.patternKey,
          p.nearThresholdCount,
          toMysqlDateTime(p.window.start),
          toMysqlDateTime(p.window.end),
          p.eventId,
          toMysqlDateTime(p.detectedAt),
        ],
      );
      return true;
    } catch (err) {
      if (isDuplicateKey(err)) return false;
      throw err;
    }
  }
}

/** event_outbox of @agricontract/eventing (V5), published by the OutboxPoller. */
export class MysqlEventOutbox implements EventOutbox<MysqlConnectionLike> {
  private readonly outbox = new Outbox(new MysqlOutboxStore());

  enqueue(tx: MysqlConnectionLike, envelope: EventEnvelope): Promise<void> {
    return this.outbox.enqueue(tx, envelope);
  }
}
