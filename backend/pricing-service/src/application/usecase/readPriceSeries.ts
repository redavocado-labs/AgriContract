import { COMMODITY, isSlug } from '../../domain/priceQuote';
import type { IngestionFailure, PriceHistoryRepository } from '../../domain/priceHistoryRepository';
import { businessToday } from '../../domain/manualPrice';
import { PriceNotFound, ValidationFailed } from '../errors';

const DAY_MS = 86_400_000;
export const HISTORY_DAYS = [30, 90, 365] as const;

export interface PriceHistory {
  commodity: typeof COMMODITY;
  province: string;
  itemName: string;
  points: Array<{ date: string; price: string }>;
}

export interface PriceOverviewRow {
  province: string;
  itemName: string;
  price: string;
  capturedAt: string;
  /** Change against the latest price captured 30 days or more before, in percent with 2 decimals; null without one. */
  changePercent30d: number | null;
}

interface ReadDeps {
  repository: PriceHistoryRepository;
  now?: () => Date;
}

/** YYYY-MM-DD, `days` calendar days before `date`. */
function daysBefore(date: string, days: number): string {
  return new Date(Date.parse(`${date}T00:00:00Z`) - days * DAY_MS).toISOString().slice(0, 10);
}

/**
 * Use case "daily reference prices for a chart" (contract getPriceHistory). Same 404 rules as
 * getPriceQuote: only COFFEE and well-formed slugs, the item inferred when the province has exactly
 * one. The window is the last `days` Vietnam calendar days, today included; days without a price
 * are absent.
 */
export async function getPriceHistory(
  deps: ReadDeps,
  commodity: string,
  provinceSlug: string,
  requestedItem: string | undefined,
  daysParam: string | undefined,
): Promise<PriceHistory> {
  const days = daysParam === undefined ? 30 : Number(daysParam);
  if (!(HISTORY_DAYS as readonly number[]).includes(days) || (daysParam !== undefined && !/^\d+$/.test(daysParam))) {
    throw new ValidationFailed([`days must be one of ${HISTORY_DAYS.join(', ')}`]);
  }
  if (commodity !== COMMODITY || !isSlug(provinceSlug) || (requestedItem !== undefined && !isSlug(requestedItem))) {
    throw new PriceNotFound();
  }
  let itemSlug = requestedItem;
  if (itemSlug === undefined) {
    const items = await deps.repository.listItems(COMMODITY, provinceSlug);
    if (items.length !== 1) {
      throw new PriceNotFound(
        items.length === 0 ? undefined : 'Several items have prices for this province; pass ?item= (see /items)',
      );
    }
    itemSlug = items[0]!.itemSlug;
  }
  const latest = await deps.repository.findLatest(COMMODITY, provinceSlug, itemSlug);
  if (!latest) throw new PriceNotFound();

  const from = daysBefore(businessToday(deps.now?.() ?? new Date()), days - 1);
  return {
    commodity: COMMODITY,
    province: latest.province,
    itemName: latest.itemName,
    points: await deps.repository.dailyPrices(COMMODITY, provinceSlug, itemSlug, from),
  };
}

/**
 * Use case "latest price of every province with its 30 day change" (contract listPriceOverview):
 * one row per (province, item) series, sorted by province then item.
 */
export async function listPriceOverview(deps: ReadDeps, commodity: unknown): Promise<PriceOverviewRow[]> {
  if (commodity !== COMMODITY) throw new ValidationFailed([`commodity must be ${COMMODITY}`]);
  const latest = await deps.repository.latestPerSeries(COMMODITY);
  const rows = await Promise.all(
    latest.map(async (q): Promise<PriceOverviewRow> => {
      const before = await deps.repository.findLatest(COMMODITY, q.provinceSlug, q.itemSlug, daysBefore(q.capturedAt, 30));
      return {
        province: q.province,
        itemName: q.itemName,
        price: q.price,
        capturedAt: q.capturedAt,
        changePercent30d: before ? percentChange(before.price, q.price) : null,
      };
    }),
  );
  return rows.sort((a, b) => a.province.localeCompare(b.province, 'vi') || a.itemName.localeCompare(b.itemName, 'vi'));
}

/** (now - then) / then in percent, 2 decimals. Prices are > 0 (price_history CHECK). */
export function percentChange(then: string, now: string): number {
  return Math.round(((Number(now) - Number(then)) / Number(then)) * 10_000) / 100;
}

/** Use case "ingestion failures, newest first" (contract listPriceIngestionFailures, OPERATOR). */
export async function listPriceIngestionFailures(
  deps: ReadDeps,
  pageParam: string | undefined,
  sizeParam: string | undefined,
): Promise<{ content: IngestionFailure[]; page: number; size: number; totalElements: number }> {
  const errors: string[] = [];
  const int = (value: string | undefined, name: string, fallback: number, min: number, max: number) => {
    if (value === undefined) return fallback;
    const n = /^\d+$/.test(value) ? Number(value) : NaN;
    if (!(n >= min && n <= max)) errors.push(`${name} must be an integer from ${min} to ${max}`);
    return n;
  };
  // The contract bounds page below only.
  const page = int(pageParam, 'page', 0, 0, Number.MAX_SAFE_INTEGER);
  const size = int(sizeParam, 'size', 20, 1, 100);
  if (errors.length > 0) throw new ValidationFailed(errors);
  const found = await deps.repository.listIngestionFailures(page, size);
  return { ...found, page, size };
}
