export const HEALTH_PATH = '/health';
export const MANUAL_PRICE_PATH = '/api/v1/prices/manual';
export const PUBLIC_PRICE_PATH = '/api/v1/prices/{commodity}/{province}';
export const PRICE_ITEMS_PATH = '/api/v1/prices/{commodity}/{province}/items';
export const PRICE_HISTORY_PATH = '/api/v1/prices/{commodity}/{province}/history';
export const PRICE_OVERVIEW_PATH = '/api/v1/prices/overview';
export const INGESTION_FAILURES_PATH = '/api/v1/admin/prices/ingestion-failures';

/** Method each known path accepts: a request with another method is a 405, an unknown path a 404. */
export const ALLOWED_METHOD: Readonly<Record<string, string>> = {
  [HEALTH_PATH]: 'GET',
  [MANUAL_PRICE_PATH]: 'POST',
  [PUBLIC_PRICE_PATH]: 'GET',
  [PRICE_ITEMS_PATH]: 'GET',
  [PRICE_HISTORY_PATH]: 'GET',
  [PRICE_OVERVIEW_PATH]: 'GET',
  [INGESTION_FAILURES_PATH]: 'GET',
};

export function allowedMethod(path: string): string | undefined {
  const exact = ALLOWED_METHOD[path];
  if (exact) return exact;
  if (/^\/api\/v1\/prices\/[^/]+\/[^/]+(?:\/items|\/history)?$/.test(path)) return 'GET';
  return undefined;
}
