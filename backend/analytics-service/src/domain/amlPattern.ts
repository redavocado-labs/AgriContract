import { createHash } from 'node:crypto';

/**
 * Structuring scan of AmlPatternScanJob (analytics-service-phase2-design.md §3.5). The three parameters are
 * fixed by the design, derived from the public 500 million VND reporting threshold, so they are constants and
 * not configuration.
 */
export const AML_SCAN = {
  /** Near-threshold band [475 000 000, 500 000 000) VND = [95%, 100%) of the threshold. */
  bandFrom: '475000000.00',
  bandTo: '500000000.00',
  /** At least this many near-threshold contracts of the same buyer-seller pair. */
  minCount: 5,
  /** Lookback of the window, counted back from the scan time. */
  lookbackDays: 90,
} as const;

/** The settled_at range a scan looks at: [start, end). */
export interface ScanWindow {
  start: Date;
  end: Date;
}

/** One buyer-seller pair with at least AML_SCAN.minCount near-threshold contracts settled in the window. */
export interface NearThresholdCluster {
  buyerId: string;
  sellerId: string;
  /** Near-threshold contracts of the pair settled in the window, any order. */
  contractIds: readonly string[];
}

export function scanWindow(scanAt: Date): ScanWindow {
  const start = new Date(scanAt.getTime());
  start.setUTCDate(start.getUTCDate() - AML_SCAN.lookbackDays);
  return { start, end: new Date(scanAt.getTime()) };
}

/**
 * Identity of a detected pattern: the pair plus the exact set of its contracts. The same cluster seen again by
 * a later scan has the same key and is not reported twice; a cluster that gained a contract has a new key.
 */
export function patternKey(cluster: NearThresholdCluster): string {
  const ids = [...new Set(cluster.contractIds)].sort();
  return createHash('sha256').update(`${cluster.buyerId}|${cluster.sellerId}|${ids.join(',')}`).digest('hex');
}

/** Contract ids sorted and without repeats, as they go into the event. */
export function sortedContractIds(cluster: NearThresholdCluster): string[] {
  return [...new Set(cluster.contractIds)].sort();
}
