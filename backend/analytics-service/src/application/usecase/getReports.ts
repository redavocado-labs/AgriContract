import {
  buildEscrowEffectivenessReport,
  buildForceMajeureTrendReport,
  buildTerminationReport,
  type EscrowEffectivenessReport,
  type ForceMajeureTrendReport,
  type TerminationReport,
} from '../../domain/reports';
import { InvalidReportQuery } from '../errors';
import type { ReportReader } from '../port';

/**
 * UC53 (design §4, D103): each call reads the fact tables of the requested period. No cache, so a contract
 * settled a moment ago is already in the report. The query string arrives raw and is checked here.
 */

const MIN_YEAR = 2000;
const MAX_YEAR = 2100;

/** `year` must be a whole number from 2000 to 2100. */
/** What the report use cases read through (the controller is handed one). */
export type { ReportReader } from '../port';

export function parseYear(raw: string | undefined): number {
  if (raw === undefined || !/^\d{4}$/.test(raw)) throw new InvalidReportQuery('year must be a 4-digit year from 2000 to 2100');
  const year = Number(raw);
  if (year < MIN_YEAR || year > MAX_YEAR) throw new InvalidReportQuery('year must be from 2000 to 2100');
  return year;
}

/** `month` must be YYYY-MM with a year from 2000 to 2100. */
export function parseMonth(raw: string | undefined): { year: number; month: number } {
  const match = raw === undefined ? null : /^(\d{4})-(0[1-9]|1[0-2])$/.exec(raw);
  if (!match) throw new InvalidReportQuery('month must be YYYY-MM');
  const year = Number(match[1]);
  if (year < MIN_YEAR || year > MAX_YEAR) throw new InvalidReportQuery('month must be in a year from 2000 to 2100');
  return { year, month: Number(match[2]) };
}

const yearRange = (year: number) => ({ from: new Date(Date.UTC(year, 0, 1)), to: new Date(Date.UTC(year + 1, 0, 1)) });

export async function getTerminationReport(reader: ReportReader, rawYear: string | undefined): Promise<TerminationReport> {
  const year = parseYear(rawYear);
  const { from, to } = yearRange(year);
  const [settled, terminations] = await Promise.all([reader.settledByCommodity(from, to), reader.terminationCounts(from, to)]);
  return buildTerminationReport(year, settled, terminations);
}

export async function getEscrowEffectiveness(reader: ReportReader, rawMonth: string | undefined): Promise<EscrowEffectivenessReport> {
  const { year, month } = parseMonth(rawMonth);
  const from = new Date(Date.UTC(year, month - 1, 1));
  const to = new Date(Date.UTC(year, month, 1));
  const totals = await reader.milestoneTotals(from, to);
  return buildEscrowEffectivenessReport(rawMonth!, totals);
}

export async function getForceMajeureTrends(reader: ReportReader, rawYear: string | undefined): Promise<ForceMajeureTrendReport> {
  const year = parseYear(rawYear);
  const { from, to } = yearRange(year);
  return buildForceMajeureTrendReport(year, await reader.forceMajeureCounts(from, to));
}
