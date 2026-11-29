/**
 * Id of the daily Tây Nguyên coffee price table in the VNSAT sector data API
 * (thitruongnongsan.gov.vn/vn/api_nganhhang.ashx?ma=CAPHE, the data behind vn/data.aspx?n=caphe).
 */
export const VNSAT_COFFEE_TABLE = 'gia-ca-phe-tai-tay-nguyen';

/**
 * The table has no item column: it is the bulk green coffee price that nguonwmy.aspx listed as
 * "Cà phê Robusta nhân xô". Keeping that name keeps the item slug of prices already stored.
 */
export const VNSAT_COFFEE_ITEM = 'Cà phê Robusta nhân xô';

/** Days of prices read per run, counted back from the latest day the table has. */
export const VNSAT_WINDOW_DAYS = 60;

/** One price exactly as the VNSAT table gives it. Converting it to a PriceQuote is a separate step. */
export interface VnsatRow {
  itemName: string;
  /** Row name, the province, e.g. "Đắk Lắk". */
  province: string;
  /** Period as YYYY-MM-DD, e.g. "2026-09-25". */
  date: string;
  /** VND/kg as published, may have decimals (the daily value is an average), e.g. 93533.33. */
  price: number;
}

/** The source no longer looks like the shape this parser was written for (design §3.3, §5). */
export class VnsatLayoutChangedError extends Error {
  constructor(detail: string) {
    super(`VNSAT page layout changed: ${detail}`);
    this.name = 'VnsatLayoutChangedError';
  }
}

interface ApiTable {
  id: unknown;
  unit?: unknown;
  periods?: unknown;
  rows?: unknown;
}

/**
 * Reads the coffee price table out of the VNSAT sector API response.
 *  - only the last VNSAT_WINDOW_DAYS days up to the table's latest period are returned;
 *  - a null value is a day without a price for that province and is skipped;
 *  - anything else that does not match the expected shape fails loudly instead of storing wrong prices.
 */
export function parseVnsatTable(body: string, windowDays = VNSAT_WINDOW_DAYS): VnsatRow[] {
  let json: unknown;
  try {
    json = JSON.parse(body);
  } catch {
    throw new VnsatLayoutChangedError('response is not JSON');
  }
  const tables = (json as { tables?: unknown } | null)?.tables;
  if (!Array.isArray(tables)) throw new VnsatLayoutChangedError('response has no tables array');
  const table = (tables as ApiTable[]).find((t) => t?.id === VNSAT_COFFEE_TABLE);
  if (!table) throw new VnsatLayoutChangedError(`table ${VNSAT_COFFEE_TABLE} not found`);
  if (table.unit !== 'VND/kg') throw new VnsatLayoutChangedError(`table unit is ${JSON.stringify(table.unit)}, expected "VND/kg"`);

  const { periods, rows } = table;
  if (!Array.isArray(periods) || periods.length === 0) throw new VnsatLayoutChangedError('table has no periods');
  if (!Array.isArray(rows) || rows.length === 0) throw new VnsatLayoutChangedError('table has no rows');
  periods.forEach((p, i) => {
    if (typeof p !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(p)) throw new VnsatLayoutChangedError(`period ${i} ${JSON.stringify(p)} is not YYYY-MM-DD`);
  });
  const dates = periods as string[];

  const latest = dates.reduce((a, b) => (b > a ? b : a));
  const from = new Date(`${latest}T00:00:00Z`);
  from.setUTCDate(from.getUTCDate() - (windowDays - 1));
  const first = from.toISOString().slice(0, 10);

  const result: VnsatRow[] = [];
  rows.forEach((row: unknown, r) => {
    const { n: province, v: values } = (row ?? {}) as { n?: unknown; v?: unknown };
    if (typeof province !== 'string' || !province.trim()) throw new VnsatLayoutChangedError(`row ${r} has no name`);
    if (!Array.isArray(values) || values.length !== dates.length) {
      throw new VnsatLayoutChangedError(`row ${province} has ${Array.isArray(values) ? values.length : 'no'} values, expected ${dates.length}`);
    }
    values.forEach((price: unknown, i) => {
      const date = dates[i]!;
      if (date < first || price === null) return;
      if (typeof price !== 'number' || !Number.isFinite(price)) {
        throw new VnsatLayoutChangedError(`row ${province} on ${date} has value ${JSON.stringify(price)}, expected a number`);
      }
      result.push({ itemName: VNSAT_COFFEE_ITEM, province: province.trim(), date, price });
    });
  });
  return result;
}
