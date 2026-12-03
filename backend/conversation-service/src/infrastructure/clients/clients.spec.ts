import {
  BUYER_ORG,
  BUYER_USER,
  CONTRACT_ID,
  RFQ_ID,
} from '../../../test/support/fixtures';
import { DisputeStatusClient, RfqSummaryClient } from './dispute-status.client';
import { MembershipClient } from './membership.client';

const json = (status: number, body: unknown) =>
  Promise.resolve(
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  );

const MEMBER = {
  userId: BUYER_USER,
  organizationId: BUYER_ORG,
  organizationName: 'Công ty A',
  tradingRole: 'BUYER',
  organizationStatus: 'VERIFIED',
  lockedUntil: null,
  permissions: ['TRADE', 'SIGN'],
  suspended: false,
};

describe('MembershipClient', () => {
  const http = (fetchImpl: jest.Mock) => ({
    baseUrl: 'http://user-service:8081',
    secret: 'internal',
    fetch: fetchImpl,
  });

  it('asks getOrganizationMembershipInternal with X-Internal-Secret', async () => {
    const fetchImpl = jest.fn(() => json(200, MEMBER));

    await expect(
      new MembershipClient(http(fetchImpl), 30_000).find(BUYER_USER, {
        fresh: true,
      }),
    ).resolves.toMatchObject({
      organizationId: BUYER_ORG,
      permissions: ['TRADE', 'SIGN'],
    });

    const [url, init] = fetchImpl.mock.calls[0] as unknown as [
      string,
      RequestInit,
    ];
    expect(url).toBe(
      `http://user-service:8081/internal/v1/organizations/members/${BUYER_USER}`,
    );
    expect(init.headers).toMatchObject({ 'X-Internal-Secret': 'internal' });
  });

  it('caches for reads only, within the TTL; never caches "not a member"', async () => {
    let now = 0;
    const fetchImpl = jest.fn(() => json(200, MEMBER));
    const client = new MembershipClient(http(fetchImpl), 30_000, () => now);

    await client.find(BUYER_USER, { fresh: false });
    await client.find(BUYER_USER, { fresh: false });
    expect(fetchImpl).toHaveBeenCalledTimes(1);

    await client.find(BUYER_USER, { fresh: true });
    expect(fetchImpl).toHaveBeenCalledTimes(2);

    now = 30_001;
    await client.find(BUYER_USER, { fresh: false });
    expect(fetchImpl).toHaveBeenCalledTimes(3);

    fetchImpl.mockImplementation(() => json(404, {}));
    await expect(client.find(BUYER_USER, { fresh: true })).resolves.toBeNull();
    await expect(client.find(BUYER_USER, { fresh: false })).resolves.toBeNull();
    expect(fetchImpl).toHaveBeenCalledTimes(5);
  });

  it.each([
    ['an HTTP 500', () => json(500, {}), 'HTTP_500'],
    [
      'a body off the contract',
      () => json(200, { ...MEMBER, tradingRole: 'ADMIN' }),
      'INVALID_RESPONSE',
    ],
    [
      'another user',
      () => json(200, { ...MEMBER, userId: CONTRACT_ID }),
      'INVALID_RESPONSE',
    ],
    [
      'a timeout',
      () =>
        Promise.reject(Object.assign(new Error('x'), { name: 'TimeoutError' })),
      'TIMEOUT',
    ],
  ])('is unavailable (503) on %s', async (_case, impl, reason) => {
    await expect(
      new MembershipClient(http(jest.fn(impl)), 30_000).find(BUYER_USER, {
        fresh: true,
      }),
    ).rejects.toMatchObject({
      status: 503,
      message: expect.stringContaining(reason) as unknown,
    });
  });
});

describe('DisputeStatusClient', () => {
  const client = (impl: () => Promise<Response>) =>
    new DisputeStatusClient({
      baseUrl: 'http://contract-service:8083',
      secret: 's',
      fetch: jest.fn(impl),
    });

  it('reads open from getContractDisputeStatus; an unknown contract has none', async () => {
    await expect(
      client(() => json(200, { contractId: CONTRACT_ID, open: true })).isOpen(
        CONTRACT_ID,
      ),
    ).resolves.toBe(true);
    await expect(
      client(() => json(200, { contractId: CONTRACT_ID, open: false })).isOpen(
        CONTRACT_ID,
      ),
    ).resolves.toBe(false);
    await expect(client(() => json(404, {})).isOpen(CONTRACT_ID)).resolves.toBe(
      false,
    );
  });

  it('is fail-closed on anything else', async () => {
    await expect(
      client(() => json(502, {})).isOpen(CONTRACT_ID),
    ).rejects.toMatchObject({ status: 503 });
    await expect(
      client(() => json(200, { contractId: CONTRACT_ID, open: 'yes' })).isOpen(
        CONTRACT_ID,
      ),
    ).rejects.toMatchObject({ status: 503 });
  });
});

describe('RfqSummaryClient', () => {
  it('returns the summary, and null when it cannot (the field is nullable)', async () => {
    const http = (impl: () => Promise<Response>) => ({
      baseUrl: 'http://rfq',
      secret: 's',
      fetch: jest.fn(impl),
    });

    await expect(
      new RfqSummaryClient(
        http(() => json(200, { rfqId: RFQ_ID, version: 2 })),
      ).latest(RFQ_ID),
    ).resolves.toEqual({ rfqId: RFQ_ID, version: 2 });
    await expect(
      new RfqSummaryClient(http(() => json(503, {}))).latest(RFQ_ID),
    ).resolves.toBeNull();
    await expect(new RfqSummaryClient(null).latest(RFQ_ID)).resolves.toBeNull();
  });
});
