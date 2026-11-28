import { terminationOutcome, type ContractTerminationFact } from './projections';

/**
 * The three Admin reports (UC53, design §4, D103). Pure arithmetic over counts and sums the read side has
 * already grouped: the classification of a termination is the one rule of projections.ts, the rates and
 * money totals are exact (money stays a two-decimal string, never a float).
 */

/** A rate rounded to 4 decimals, or null when there is nothing to divide by (not the same as 0). */
export type Rate = number | null;

/** numerator / denominator, half-up to 4 decimals, null when the denominator is 0. Both are non-negative. */
export function rate(numerator: bigint, denominator: bigint): Rate {
  if (denominator === 0n) return null;
  const scaled = (numerator * 20_000n) / denominator; // 2 x the 4-decimal result, for half-up rounding
  return Number((scaled + 1n) / 2n) / 10_000;
}

// ---------- 4.1 terminations ----------

/** Contracts settled in the year, per commodity. */
export interface SettledCount {
  commodity: string;
  settled: number;
}

/**
 * Terminations in the year grouped by type and final breaching role. commodity is null when the contract has
 * no dim_contract row, which is the case of an offer withdrawn before signing (never signed, no contract.signed).
 */
export interface TerminationCount {
  commodity: string | null;
  terminationType: ContractTerminationFact['terminationType'];
  finalBreachingRole: ContractTerminationFact['finalBreachingRole'];
  count: number;
}

export interface TerminationRow {
  commodity: string;
  totalSettled: number;
  sellerBreaches: number;
  buyerBreaches: number;
  mutualExits: number;
  noFaultExits: number;
  sellerBreachRate: Rate;
  buyerBreachRate: Rate;
}

export interface TerminationReport {
  year: number;
  withdrawnOffers: number;
  data: TerminationRow[];
}

export function buildTerminationReport(
  year: number,
  settled: readonly SettledCount[],
  terminations: readonly TerminationCount[],
): TerminationReport {
  const rows = new Map<string, Omit<TerminationRow, 'sellerBreachRate' | 'buyerBreachRate'>>();
  const row = (commodity: string) => {
    let r = rows.get(commodity);
    if (!r) {
      r = { commodity, totalSettled: 0, sellerBreaches: 0, buyerBreaches: 0, mutualExits: 0, noFaultExits: 0 };
      rows.set(commodity, r);
    }
    return r;
  };
  let withdrawnOffers = 0;

  for (const s of settled) row(s.commodity).totalSettled += s.settled;
  for (const t of terminations) {
    const outcome = terminationOutcome(t);
    // D50: a withdrawn offer was never a contract, so it is outside every row and every rate.
    if (outcome === 'PRE_SIGN_WITHDRAWAL') {
      withdrawnOffers += t.count;
      continue;
    }
    // A signed contract always has its dimension row; without one there is no commodity to file it under.
    if (t.commodity === null) continue;
    const r = row(t.commodity);
    if (outcome === 'SELLER_BREACH') r.sellerBreaches += t.count;
    else if (outcome === 'BUYER_BREACH') r.buyerBreaches += t.count;
    else if (outcome === 'MUTUAL_EXIT') r.mutualExits += t.count;
    else if (outcome === 'NO_FAULT_EXIT') r.noFaultExits += t.count;
    // UNATTRIBUTED_BREACH: nobody is blamed instead of guessing a side (projections.ts).
  }

  const data = [...rows.values()]
    .sort((a, b) => a.commodity.localeCompare(b.commodity))
    .map((r) => {
      // Mutual and no-fault exits are not in the denominator: they are not defaults (design §3.4).
      const base = BigInt(r.totalSettled + r.sellerBreaches + r.buyerBreaches);
      return {
        ...r,
        sellerBreachRate: rate(BigInt(r.sellerBreaches), base),
        buyerBreachRate: rate(BigInt(r.buyerBreaches), base),
      };
    });
  return { year, withdrawnOffers, data };
}

// ---------- 4.2 escrow effectiveness ----------

/** Sums over the milestone facts resolved in the month; money as two-decimal strings ("0.00" when none). */
export interface MilestoneTotals {
  milestoneCount: number;
  locked: string;
  actual: string;
  shortfall: string;
  forceMajeureShortfall: string;
}

export interface EscrowEffectivenessReport {
  month: string;
  metrics: {
    milestoneCount: number;
    totalLockedVolume: string;
    totalActualDisbursed: string;
    totalShortfallDelta: string;
    escrowEfficiencyRate: Rate;
    forceMajeureImpact: string;
  };
}

function cents(amount: string): bigint {
  const match = /^(-?)(\d+)\.(\d{2})$/.exec(amount);
  if (!match) throw new Error(`Not a money amount with two decimals: ${amount}`);
  const value = BigInt(match[2]! + match[3]!);
  return match[1] ? -value : value;
}

export function buildEscrowEffectivenessReport(month: string, t: MilestoneTotals): EscrowEffectivenessReport {
  return {
    month,
    metrics: {
      milestoneCount: t.milestoneCount,
      totalLockedVolume: t.locked,
      totalActualDisbursed: t.actual,
      totalShortfallDelta: t.shortfall,
      escrowEfficiencyRate: rate(cents(t.actual), cents(t.locked)),
      forceMajeureImpact: t.forceMajeureShortfall,
    },
  };
}

// ---------- 4.3 force majeure trends ----------

/** Force-majeure milestones resolved in the year, per commodity and month (YYYY-MM). */
export interface ForceMajeureCount {
  commodity: string;
  month: string;
  incidents: number;
}

export interface ForceMajeureTrendReport {
  year: number;
  totalIncidents: number;
  byCommodity: Record<string, number>;
  byMonth: Array<{ month: string; incidents: number }>;
  peakMonths: string[];
}

export function buildForceMajeureTrendReport(year: number, counts: readonly ForceMajeureCount[]): ForceMajeureTrendReport {
  const byCommodity: Record<string, number> = {};
  const months = new Map<string, number>();
  let totalIncidents = 0;
  for (const c of counts) {
    if (c.incidents <= 0) continue;
    totalIncidents += c.incidents;
    byCommodity[c.commodity] = (byCommodity[c.commodity] ?? 0) + c.incidents;
    months.set(c.month, (months.get(c.month) ?? 0) + c.incidents);
  }
  const byMonth = [...months.entries()]
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([month, incidents]) => ({ month, incidents }));
  const peak = Math.max(0, ...byMonth.map((m) => m.incidents));
  const peakMonths = peak === 0 ? [] : byMonth.filter((m) => m.incidents === peak).map((m) => m.month);
  return { year, totalIncidents, byCommodity, byMonth, peakMonths };
}
