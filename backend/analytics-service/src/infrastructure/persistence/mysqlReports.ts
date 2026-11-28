import { ReportsUnavailable } from '../../application/errors';
import type { ReportReader } from '../../application/port';
import type { TerminationType, PartyRole } from '../../domain/projections';
import type { ForceMajeureCount, MilestoneTotals, SettledCount, TerminationCount } from '../../domain/reports';
import { toMysqlDateTime } from './ingestedEventStore';

/** The part of a mysql2 pool the reports use. */
export interface Queryable {
  query(sql: string, values?: unknown[]): Promise<[unknown, unknown]>;
}

/**
 * The UC53 queries (design §4, D103), straight on the fact tables with their time indexes. Commodity comes
 * from dim_contract (LEFT JOIN for terminations: a withdrawn offer has no dimension row). The pool is the
 * one AnalyticsLifecycle creates at startup; before that the reports answer 503.
 */
export class MysqlReportReader implements ReportReader {
  constructor(private readonly pool: () => Queryable | undefined) {}

  private async rows<T>(sql: string, values: unknown[]): Promise<T[]> {
    const pool = this.pool();
    if (!pool) throw new ReportsUnavailable();
    const [rows] = await pool.query(sql, values);
    return rows as T[];
  }

  async settledByCommodity(from: Date, to: Date): Promise<SettledCount[]> {
    const rows = await this.rows<{ commodity: string; settled: number | string }>(
      `SELECT d.commodity, COUNT(*) AS settled
         FROM fact_contract_settlement s
         JOIN dim_contract d ON d.contract_id = s.contract_id
        WHERE s.settled_at >= ? AND s.settled_at < ?
        GROUP BY d.commodity`,
      [toMysqlDateTime(from), toMysqlDateTime(to)],
    );
    return rows.map((r) => ({ commodity: r.commodity, settled: Number(r.settled) }));
  }

  async terminationCounts(from: Date, to: Date): Promise<TerminationCount[]> {
    const rows = await this.rows<{
      commodity: string | null;
      termination_type: TerminationType;
      final_breaching_role: PartyRole | null;
      n: number | string;
    }>(
      `SELECT d.commodity, t.termination_type, t.final_breaching_role, COUNT(*) AS n
         FROM fact_contract_termination t
         LEFT JOIN dim_contract d ON d.contract_id = t.contract_id
        WHERE t.terminated_at >= ? AND t.terminated_at < ?
        GROUP BY d.commodity, t.termination_type, t.final_breaching_role`,
      [toMysqlDateTime(from), toMysqlDateTime(to)],
    );
    return rows.map((r) => ({
      commodity: r.commodity,
      terminationType: r.termination_type,
      finalBreachingRole: r.final_breaching_role,
      count: Number(r.n),
    }));
  }

  async milestoneTotals(from: Date, to: Date): Promise<MilestoneTotals> {
    const [r] = await this.rows<{
      n: number | string;
      locked: string | null;
      actual: string | null;
      shortfall: string | null;
      fm_shortfall: string | null;
    }>(
      `SELECT COUNT(*) AS n,
              SUM(locked_amount) AS locked,
              SUM(actual_amount) AS actual,
              SUM(delta_shortfall_amount) AS shortfall,
              SUM(CASE WHEN has_force_majeure THEN delta_shortfall_amount ELSE 0 END) AS fm_shortfall
         FROM fact_milestone_performance
        WHERE resolved_at >= ? AND resolved_at < ?`,
      [toMysqlDateTime(from), toMysqlDateTime(to)],
    );
    return {
      milestoneCount: Number(r?.n ?? 0),
      locked: money(r?.locked),
      actual: money(r?.actual),
      shortfall: money(r?.shortfall),
      forceMajeureShortfall: money(r?.fm_shortfall),
    };
  }

  async forceMajeureCounts(from: Date, to: Date): Promise<ForceMajeureCount[]> {
    const rows = await this.rows<{ commodity: string; month: string; n: number | string }>(
      `SELECT d.commodity, DATE_FORMAT(f.resolved_at, '%Y-%m') AS month, COUNT(*) AS n
         FROM fact_milestone_performance f
         JOIN dim_contract d ON d.contract_id = f.contract_id
        WHERE f.has_force_majeure AND f.resolved_at >= ? AND f.resolved_at < ?
        GROUP BY d.commodity, month`,
      [toMysqlDateTime(from), toMysqlDateTime(to)],
    );
    return rows.map((r) => ({ commodity: r.commodity, month: r.month, incidents: Number(r.n) }));
  }
}

/** A DECIMAL sum as MySQL returns it ("123.45", "123.4500" or null for no rows) to exactly two decimals. */
export function money(value: string | null | undefined): string {
  if (value === null || value === undefined) return '0.00';
  const match = /^(-?)(\d+)(?:\.(\d+))?$/.exec(value);
  if (!match) throw new Error(`Unexpected DECIMAL value from MySQL: ${value}`);
  const fraction = (match[3] ?? '').padEnd(2, '0');
  if (/[1-9]/.test(fraction.slice(2))) throw new Error(`Money with more than two decimals: ${value}`);
  return `${match[1]}${match[2]}.${fraction.slice(0, 2)}`;
}
