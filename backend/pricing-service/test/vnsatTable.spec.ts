import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { VnsatLayoutChangedError, parseVnsatTable } from '../src/infrastructure/vnsat/vnsatTable';
import { deepEqual } from './deepEqual';

/**
 * Trimmed from https://thitruongnongsan.gov.vn/vn/api_nganhhang.ashx?ma=CAPHE, captured 2026-11-29:
 * the last 50 periods (2026-07-20 .. 2026-09-25) of the Tây Nguyên coffee table plus one other table.
 */
const fixture = readFileSync(resolve(__dirname, 'fixtures/vnsat-caphe-api.json'), 'utf8');

/** A response with only the coffee table, built from the given periods and rows. */
function api(periods: unknown, rows: unknown, unit: unknown = 'VND/kg'): string {
  return JSON.stringify({ tables: [{ id: 'gia-ca-phe-tai-tay-nguyen', unit, periods, rows }] });
}

describe('parseVnsatTable', () => {
  it('reads the last 60 days of the coffee table, every province, values exactly as published', () => {
    const rows = parseVnsatTable(fixture);

    // 2026-09-25 is the latest period, so the window starts on 2026-07-28: 44 periods x 2 provinces.
    assert.equal(rows.length, 88);
    deepEqual(rows[0], { itemName: 'Cà phê Robusta nhân xô', province: 'Đắk Lắk', date: '2026-07-28', price: 96433.33 });
    deepEqual(rows[43], { itemName: 'Cà phê Robusta nhân xô', province: 'Đắk Lắk', date: '2026-09-25', price: 92433.33 });
    deepEqual(rows[87], { itemName: 'Cà phê Robusta nhân xô', province: 'Lâm Đồng', date: '2026-09-25', price: 92000 });
  });

  it('skips a day without a price (null) for that province', () => {
    const rows = parseVnsatTable(api(['2026-09-24', '2026-09-25'], [{ n: 'Đắk Lắk', v: [null, 92433.33] }]));

    deepEqual(rows, [{ itemName: 'Cà phê Robusta nhân xô', province: 'Đắk Lắk', date: '2026-09-25', price: 92433.33 }]);
  });

  it('fails loudly when the response is not the expected JSON or the coffee table is missing', () => {
    for (const bad of ['<html>Bảo trì hệ thống</html>', '{}', JSON.stringify({ tables: [{ id: 'other' }] })]) {
      assert.throws(() => parseVnsatTable(bad), VnsatLayoutChangedError, bad);
    }
  });

  it('fails loudly when the table shape changes', () => {
    const cases = [
      api(['2026-09-25'], [{ n: 'Đắk Lắk', v: [92433.33] }], 'nghìn đồng/kg'),
      api([], [{ n: 'Đắk Lắk', v: [] }]),
      api(['25/09/2026'], [{ n: 'Đắk Lắk', v: [92433.33] }]),
      api(['2026-09-25'], []),
      api(['2026-09-25'], [{ v: [92433.33] }]),
      api(['2026-09-24', '2026-09-25'], [{ n: 'Đắk Lắk', v: [92433.33] }]),
      api(['2026-09-25'], [{ n: 'Đắk Lắk', v: ['92.433'] }]),
    ];
    for (const bad of cases) assert.throws(() => parseVnsatTable(bad), VnsatLayoutChangedError, bad);
  });
});
