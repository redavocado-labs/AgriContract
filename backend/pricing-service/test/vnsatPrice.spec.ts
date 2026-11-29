import assert from 'node:assert/strict';
import { isoDate, toVnsatPrice, vndPerKg } from '../src/infrastructure/vnsat/vnsatPrice';
import { VnsatLayoutChangedError } from '../src/infrastructure/vnsat/vnsatTable';
import { deepEqual } from './deepEqual';

describe('toVnsatPrice', () => {
  it('converts a VNSAT row to the formats price_history uses', () => {
    const row = { itemName: 'Cà phê Robusta nhân xô', province: 'Đắk Lắk', date: '2026-09-25', price: 92433.33 };

    deepEqual(toVnsatPrice(row), {
      itemName: 'Cà phê Robusta nhân xô',
      province: 'Đắk Lắk',
      price: '92433.33',
      capturedAt: '2026-09-25',
    });
  });
});

describe('vndPerKg', () => {
  it('writes VND/kg with 2 decimals, rounding averages to the cent', () => {
    assert.equal(vndPerKg(92000), '92000.00');
    assert.equal(vndPerKg(92433.33), '92433.33');
    assert.equal(vndPerKg(93533.333333), '93533.33');
    assert.equal(vndPerKg(0.5), '0.50');
  });

  it('rejects a price that is not a positive amount', () => {
    for (const bad of [0, -87333, Number.NaN, Number.POSITIVE_INFINITY]) {
      assert.throws(() => vndPerKg(bad), VnsatLayoutChangedError, String(bad));
    }
  });

  it('rejects a price above the 99999999.99 VND/kg the column can hold', () => {
    assert.equal(vndPerKg(99_999_999.99), '99999999.99');
    assert.throws(() => vndPerKg(100_000_000), VnsatLayoutChangedError);
  });
});

describe('isoDate', () => {
  it('keeps a real YYYY-MM-DD date', () => {
    assert.equal(isoDate('2026-09-25'), '2026-09-25');
    assert.equal(isoDate('2028-02-29'), '2028-02-29');
  });

  it('rejects other formats and dates that do not exist', () => {
    for (const bad of ['25-09-2026', '25/09/2026', '2026-9-25', '2026-02-31', '2026-02-29', '2026-13-01', '']) {
      assert.throws(() => isoDate(bad), VnsatLayoutChangedError, bad);
    }
  });
});
