import { parseVnsatTable, VnsatLayoutChangedError, type VnsatRow } from './vnsatTable';

/**
 * VNSAT sector data API for coffee. nguonwmy.aspx no longer has the price filter form (#716); the same
 * prices are now served as JSON to vn/data.aspx?n=caphe.
 */
export const DEFAULT_VNSAT_URL = 'https://thitruongnongsan.gov.vn/vn/api_nganhhang.ashx?ma=CAPHE';

interface ResponseLike {
  ok: boolean;
  status: number;
  headers: { get(name: string): string | null };
  text(): Promise<string>;
}

export type VnsatFetch = (url: string, init?: RequestInit) => Promise<ResponseLike>;

/** One GET of the VNSAT coffee data API, then the daily Tây Nguyên price table is read out of it. */
export async function scrapeVnsatCoffee(
  options: { url?: string; timeoutMs?: number; fetcher?: VnsatFetch } = {},
): Promise<VnsatRow[]> {
  const url = options.url ?? DEFAULT_VNSAT_URL;
  const timeoutMs = options.timeoutMs ?? 12_000;
  const fetcher = options.fetcher ?? (fetch as unknown as VnsatFetch);
  const response = await fetcher(url, {
    method: 'GET',
    headers: {
      'User-Agent': 'AgriContract-PricingService/1.0 (+non-commercial research)',
      Accept: 'application/json',
    },
    signal: AbortSignal.timeout(timeoutMs),
  });
  if (!response.ok) throw new Error(`VNSAT data API GET returned HTTP ${response.status}`);
  const type = response.headers.get('content-type') ?? '';
  if (!type.includes('json')) throw new VnsatLayoutChangedError(`content type is "${type}", expected JSON`);
  return parseVnsatTable(await response.text());
}
