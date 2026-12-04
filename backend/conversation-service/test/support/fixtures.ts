import type { Actor } from '../../src/application/access';
import type { Membership } from '../../src/application/ports';
import type { Conversation } from '../../src/domain/conversation';

export const BUYER_ORG = '11111111-1111-4111-8111-111111111111';
export const SELLER_ORG = '22222222-2222-4222-8222-222222222222';
export const OTHER_ORG = '33333333-3333-4333-8333-333333333333';

export const BUYER_USER = 'aaaaaaaa-0000-4000-8000-000000000001';
export const BUYER_VIEWER = 'aaaaaaaa-0000-4000-8000-000000000002';
export const SELLER_USER = 'bbbbbbbb-0000-4000-8000-000000000001';
export const OTHER_USER = 'cccccccc-0000-4000-8000-000000000001';
export const OPERATOR_USER = 'dddddddd-0000-4000-8000-000000000001';

export const RFQ_ID = '44444444-4444-4444-8444-444444444444';
export const LISTING_ID = '55555555-5555-4555-8555-555555555555';
export const CONTRACT_ID = '66666666-6666-4666-8666-666666666666';
export const CONTRACT_ID_2 = '66666666-6666-4666-8666-000000000002';
export const CONVERSATION_ID = '77777777-7777-4777-8777-777777777777';
export const IDEMPOTENCY_KEY = '88888888-8888-4888-8888-888888888888';

export const actor = (userId: string, ...roles: string[]): Actor => ({
  userId,
  roles,
});

export const membership = (
  userId: string,
  organizationId: string,
  overrides: Partial<Membership> = {},
): Membership => ({
  userId,
  organizationId,
  organizationName: null,
  tradingRole: organizationId === SELLER_ORG ? 'SELLER' : 'BUYER',
  organizationStatus: 'VERIFIED',
  lockedUntil: null,
  permissions: ['TRADE'],
  suspended: false,
  ...overrides,
});

export const conversation = (
  overrides: Partial<Conversation> = {},
): Conversation => ({
  conversationId: CONVERSATION_ID,
  buyerOrganizationId: BUYER_ORG,
  sellerOrganizationId: SELLER_ORG,
  rfqId: RFQ_ID,
  origin: 'RFQ',
  sellerVisible: true,
  status: 'OPEN',
  lastSequence: 0,
  lastMessageAt: null,
  createdAt: new Date('2026-12-01T00:00:00.000Z'),
  ...overrides,
});
