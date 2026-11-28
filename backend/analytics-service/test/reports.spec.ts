/**
 * UC53 report arithmetic (design §4, D103): classification of terminations, breach rates, escrow
 * effectiveness and force-majeure peaks. Pure domain and use-case input checks, no database.
 */
import assert from 'node:assert/strict';
import { InvalidReportQuery } from '../src/application/errors';
import { parseMonth, parseYear } from '../src/application/usecase/getReports';
import {
  buildEscrowEffectivenessReport,
  buildForceMajeureTrendReport,
  buildTerminationReport,
  rate,
  type TerminationCount,
} from '../src/domain/reports';
import { money } from '../src/infrastructure/persistence/mysqlReports';
import { deepEqual } from './deepEqual';

const t = (
  terminationType: TerminationCount['terminationType'],
  count: number,
  finalBreachingRole: TerminationCount['finalBreachingRole'] = null,
  commodity: string | null = 'COFFEE',
): TerminationCount => ({ commodity, terminationType, finalBreachingRole, count });

describe('terminations report', () => {
  it('reproduces the design example: 9 seller breaches out of 120 + 9 + 4 is 0.0677', () => {
    const report = buildTerminationReport(
      2026,
      [{ commodity: 'COFFEE', settled: 120 }],
      [
        t('TERMINATION_FOR_BREACH', 9, 'SELLER'),
        t('TERMINATION_FOR_BREACH', 4, 'BUYER'),
        t('MUTUAL_TERMINATION', 4),
        t('MUTUAL_REPLACEMENT', 2),
        t('TERMINATION_FOR_FORCE_MAJEURE', 1),
        t('ACTIVATION_FAILURE', 1),
      ],
    );
    deepEqual(report, {
      year: 2026,
      withdrawnOffers: 0,
      data: [
        {
          commodity: 'COFFEE',
          totalSettled: 120,
          sellerBreaches: 9,
          buyerBreaches: 4,
          mutualExits: 6,
          noFaultExits: 2,
          sellerBreachRate: 0.0677,
          buyerBreachRate: 0.0301,
        },
      ],
    });
  });

  it('a withdrawn offer is counted apart and changes no row or rate (D50)', () => {
    const settled = [{ commodity: 'COFFEE', settled: 3 }];
    const breaches = [t('TERMINATION_FOR_BREACH', 1, 'SELLER')];
    const without = buildTerminationReport(2026, settled, breaches);
    const withOffers = buildTerminationReport(2026, settled, [...breaches, t('WITHDRAW_OFFER', 5, null, null)]);
    assert.equal(withOffers.withdrawnOffers, 5);
    deepEqual(withOffers.data, without.data);
  });

  it('activation failure is a no-fault exit, outside the breach denominator', () => {
    const report = buildTerminationReport(2026, [{ commodity: 'COFFEE', settled: 1 }], [
      t('ACTIVATION_FAILURE', 3),
      t('TERMINATION_FOR_BREACH', 1, 'BUYER'),
    ]);
    assert.equal(report.data[0]!.noFaultExits, 3);
    assert.equal(report.data[0]!.buyerBreachRate, 0.5); // 1 / (1 + 0 + 1)
  });

  it('a breach without a final role blames nobody; the requester is never read', () => {
    const report = buildTerminationReport(2026, [], [t('TERMINATION_FOR_BREACH', 2, null)]);
    deepEqual(report.data[0], {
      commodity: 'COFFEE',
      totalSettled: 0,
      sellerBreaches: 0,
      buyerBreaches: 0,
      mutualExits: 0,
      noFaultExits: 0,
      sellerBreachRate: null,
      buyerBreachRate: null,
    });
  });

  it('a commodity with only mutual exits has null rates, not 0', () => {
    const report = buildTerminationReport(2026, [], [t('MUTUAL_TERMINATION', 2)]);
    assert.equal(report.data[0]!.sellerBreachRate, null);
  });

  it('no data in the year is an empty list', () => {
    deepEqual(buildTerminationReport(2031, [], []), { year: 2031, withdrawnOffers: 0, data: [] });
  });
});

describe('escrow effectiveness report', () => {
  it('rate is disbursed over locked, money stays exact strings', () => {
    const report = buildEscrowEffectivenessReport('2026-10', {
      milestoneCount: 3,
      locked: '5000000000.00',
      actual: '4850000000.00',
      shortfall: '150000000.00',
      forceMajeureShortfall: '50000000.00',
    });
    deepEqual(report, {
      month: '2026-10',
      metrics: {
        milestoneCount: 3,
        totalLockedVolume: '5000000000.00',
        totalActualDisbursed: '4850000000.00',
        totalShortfallDelta: '150000000.00',
        escrowEfficiencyRate: 0.97,
        forceMajeureImpact: '50000000.00',
      },
    });
  });

  it('a month without milestones has a null rate', () => {
    const report = buildEscrowEffectivenessReport('2026-01', {
      milestoneCount: 0,
      locked: '0.00',
      actual: '0.00',
      shortfall: '0.00',
      forceMajeureShortfall: '0.00',
    });
    assert.equal(report.metrics.escrowEfficiencyRate, null);
  });
});

describe('force majeure trends report', () => {
  it('sums per commodity and month, peak months keep every tie', () => {
    const report = buildForceMajeureTrendReport(2026, [
      { commodity: 'COFFEE', month: '2026-10', incidents: 4 },
      { commodity: 'COFFEE', month: '2026-09', incidents: 4 },
      { commodity: 'COFFEE', month: '2026-11', incidents: 1 },
    ]);
    deepEqual(report, {
      year: 2026,
      totalIncidents: 9,
      byCommodity: { COFFEE: 9 },
      byMonth: [
        { month: '2026-09', incidents: 4 },
        { month: '2026-10', incidents: 4 },
        { month: '2026-11', incidents: 1 },
      ],
      peakMonths: ['2026-09', '2026-10'],
    });
  });

  it('a year without incidents has no peak month', () => {
    deepEqual(buildForceMajeureTrendReport(2026, []), { year: 2026, totalIncidents: 0, byCommodity: {}, byMonth: [], peakMonths: [] });
  });
});

describe('rate and money helpers', () => {
  it('rounds half up to 4 decimals', () => {
    assert.equal(rate(1n, 3n), 0.3333);
    assert.equal(rate(2n, 3n), 0.6667);
    assert.equal(rate(1n, 8n), 0.125);
    assert.equal(rate(5n, 5n), 1);
    assert.equal(rate(0n, 0n), null);
  });

  it('normalises MySQL DECIMAL sums to two decimals', () => {
    assert.equal(money(null), '0.00');
    assert.equal(money('12.5'), '12.50');
    assert.equal(money('12.3400'), '12.34');
    assert.equal(money('-7.00'), '-7.00');
    assert.throws(() => money('1.234'));
  });
});

describe('query parameters', () => {
  it('year is a 4-digit year from 2000 to 2100', () => {
    assert.equal(parseYear('2026'), 2026);
    for (const bad of [undefined, '', '26', '2026.5', '1999', '2101', 'abcd', ' 2026']) {
      assert.throws(() => parseYear(bad), InvalidReportQuery, String(bad));
    }
  });

  it('month is YYYY-MM', () => {
    deepEqual(parseMonth('2026-01'), { year: 2026, month: 1 });
    for (const bad of [undefined, '2026-13', '2026-1', '2026/01', '1999-12', '2026-00']) {
      assert.throws(() => parseMonth(bad), InvalidReportQuery, String(bad));
    }
  });
});
