import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { DEFAULT_VNSAT_URL, scrapeVnsatCoffee, type VnsatFetch } from '../src/infrastructure/vnsat/vnsatScraper';
import { VnsatLayoutChangedError } from '../src/infrastructure/vnsat/vnsatTable';

const fixture = readFileSync(resolve(__dirname, 'fixtures/vnsat-caphe-api.json'), 'utf8');

/** A fetcher that answers every call with the given body and content type, recording the calls. */
function respond(body: string, contentType = 'application/json; charset=utf-8') {
  const calls: Array<{ url: string; init?: RequestInit }> = [];
  const fetcher: VnsatFetch = async (url, init) => {
    calls.push({ url, init });
    return {
      ok: true,
      status: 200,
      headers: { get: (name) => (name.toLowerCase() === 'content-type' ? contentType : null) },
      text: async () => body,
    };
  };
  return { calls, fetcher };
}

describe('scrapeVnsatCoffee', () => {
  it('reads the coffee table with one GET of the VNSAT data API', async () => {
    const { calls, fetcher } = respond(fixture);

    const rows = await scrapeVnsatCoffee({ fetcher });

    assert.equal(DEFAULT_VNSAT_URL, 'https://thitruongnongsan.gov.vn/vn/api_nganhhang.ashx?ma=CAPHE');
    assert.equal(calls.length, 1);
    assert.equal(calls[0]?.url, DEFAULT_VNSAT_URL);
    assert.equal(calls[0]?.init?.method, 'GET');
    assert.equal(rows.length, 88);
    assert.deepEqual(rows.at(-1), { itemName: 'Cà phê Robusta nhân xô', province: 'Lâm Đồng', date: '2026-09-25', price: 92000 });
  });

  it('uses the configured URL', async () => {
    const { calls, fetcher } = respond(fixture);

    await scrapeVnsatCoffee({ url: 'https://vnsat.example/api?ma=CAPHE', fetcher });

    assert.equal(calls[0]?.url, 'https://vnsat.example/api?ma=CAPHE');
  });

  it('fails loudly when the source answers with an HTML page instead of JSON', async () => {
    const { fetcher } = respond('<html>Bảo trì hệ thống</html>', 'text/html; charset=utf-8');

    await assert.rejects(scrapeVnsatCoffee({ fetcher }), VnsatLayoutChangedError);
  });

  it('fails loudly for non-200 source responses', async () => {
    const fetcher: VnsatFetch = async () => ({ ok: false, status: 503, headers: { get: () => null }, text: async () => '' });
    await assert.rejects(scrapeVnsatCoffee({ fetcher }), /HTTP 503/);
  });
});
