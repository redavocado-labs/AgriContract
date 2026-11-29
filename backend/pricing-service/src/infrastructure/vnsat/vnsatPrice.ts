import { VnsatLayoutChangedError, type VnsatRow } from './vnsatTable';

/** A VNSAT row in the formats price_history uses (design §2). */
export interface VnsatPrice {
  itemName: string;
  province: string;
  /** VND/kg with 2 decimals, e.g. "93533.33" (same shape as the manual entry). */
  price: string;
  /** Date the price applies, YYYY-MM-DD. */
  capturedAt: string;
}

/** price_history.price is DECIMAL(10,2): at most 99999999.99. */
const MAX_PRICE = 99_999_999.99;
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

export function toVnsatPrice(row: VnsatRow): VnsatPrice {
  return {
    itemName: row.itemName,
    province: row.province,
    price: vndPerKg(row.price),
    capturedAt: isoDate(row.date),
  };
}

/** 93533.333 -> "93533.33". VNSAT publishes VND/kg as a JSON number, sometimes with decimals. */
export function vndPerKg(value: number): string {
  if (!Number.isFinite(value) || value <= 0) throw new VnsatLayoutChangedError(`price ${value} is not a positive VND/kg amount`);
  const rounded = Math.round(value * 100) / 100;
  if (rounded > MAX_PRICE) throw new VnsatLayoutChangedError(`price ${value} is above 99999999.99`);
  return rounded.toFixed(2);
}

/** Checks a YYYY-MM-DD period. Rejects dates that do not exist, such as 2026-02-31. */
export function isoDate(text: string): string {
  const parsed = new Date(`${text}T00:00:00Z`);
  if (!ISO_DATE.test(text) || Number.isNaN(parsed.getTime()) || parsed.toISOString().slice(0, 10) !== text) {
    throw new VnsatLayoutChangedError(`date "${text}" is not a real YYYY-MM-DD date`);
  }
  return text;
}
