/**
 * Contract test: the conversation routes, request and response bodies against
 * contracts/events/supplementary-services-api.yaml, read from the repository.
 * If the contract changes, this fails until the code follows it.
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import Ajv2020 from 'ajv/dist/2020';
import addFormats from 'ajv-formats';
import { load } from 'js-yaml';
import { RequestMethod } from '@nestjs/common';
import { METHOD_METADATA, PATH_METADATA } from '@nestjs/common/constants';
import { parseSendMessageRequest } from '../../src/application/conversation.use-cases';
import { ConversationError } from '../../src/application/errors';
import { conversationView, messageView } from '../../src/application/views';
import { BINDING_NOTICE } from '../../src/domain/conversation';
import {
  SYSTEM_EVENTS,
  MESSAGE_TYPES,
  sealMessage,
  GENESIS_HASH,
} from '../../src/domain/message';
import {
  AdminConversationsController,
  ConversationsController,
} from '../../src/infrastructure/http/conversations.controller';
import { conversation, CONTRACT_ID, LISTING_ID } from '../support/fixtures';

const CONTRACT = join(
  __dirname,
  '../../../../contracts/events/supplementary-services-api.yaml',
);

interface Operation {
  operationId: string;
  'x-owner': string;
  'x-auth': string;
  parameters?: Array<{ name: string; in: string; required?: boolean }>;
}
interface OpenApi {
  paths: Record<string, Record<string, Operation>>;
  components: { schemas: Record<string, Record<string, unknown>> };
}

const api = load(readFileSync(CONTRACT, 'utf8')) as OpenApi;
const schemas = api.components.schemas;

const compile = (name: string) => {
  const ajv = new Ajv2020({ strict: false, allErrors: true });
  addFormats(ajv);
  ajv.addSchema({ $id: 'api', components: api.components });
  return ajv.compile({ $ref: `api#/components/schemas/${name}` });
};

const sorted = (values: Iterable<string>) => [...values].sort();

const OPERATIONS: Array<[string, string, string]> = [
  ['get', '/api/v1/conversations', 'listMyConversations'],
  ['post', '/api/v1/conversations', 'openRfqConversation'],
  ['get', '/api/v1/conversations/unread-count', 'countMyUnreadMessages'],
  ['get', '/api/v1/conversations/{conversationId}', 'getConversation'],
  [
    'get',
    '/api/v1/conversations/{conversationId}/messages',
    'listConversationMessages',
  ],
  [
    'post',
    '/api/v1/conversations/{conversationId}/messages',
    'sendConversationMessage',
  ],
  [
    'post',
    '/api/v1/conversations/{conversationId}/read',
    'markConversationRead',
  ],
  ['get', '/api/v1/admin/conversations', 'listConversationsForStaff'],
  [
    'get',
    '/api/v1/admin/conversations/{conversationId}/messages',
    'readConversationForDispute',
  ],
];

/** The routes the controllers declare, as "<method> <path>". */
const implemented = (): string[] => {
  const routes: string[] = [];
  for (const controller of [
    ConversationsController,
    AdminConversationsController,
  ]) {
    const base = Reflect.getMetadata(PATH_METADATA, controller) as string;
    const proto = controller.prototype as unknown as Record<string, unknown>;
    for (const name of Object.getOwnPropertyNames(proto)) {
      const handler = proto[name];
      if (typeof handler !== 'function' || name === 'constructor') continue;
      const path = Reflect.getMetadata(PATH_METADATA, handler) as
        string | undefined;
      const method = Reflect.getMetadata(METHOD_METADATA, handler) as
        RequestMethod | undefined;
      if (path === undefined || method === undefined) continue;
      const full = `/${base}${path === '/' ? '' : `/${path}`}`.replace(
        /:(\w+)/g,
        '{$1}',
      );
      routes.push(`${RequestMethod[method].toLowerCase()} ${full}`);
    }
  }
  return routes;
};

describe('conversation-service routes (supplementary-services-api.yaml)', () => {
  it('implements every conversation-service REST operation, and only those', () => {
    const owned = Object.entries(api.paths).flatMap(([path, ops]) =>
      Object.entries(ops)
        .filter(
          ([, op]) =>
            op['x-owner'] === 'conversation-service' &&
            !path.startsWith('/ws/'),
        )
        .map(
          ([method, op]) =>
            [method, path, op.operationId] as [string, string, string],
        ),
    );

    expect(sorted(owned.map((o) => o.join(' ')))).toEqual(
      sorted(OPERATIONS.map((o) => o.join(' '))),
    );
    expect(sorted(implemented())).toEqual(
      sorted(OPERATIONS.map(([m, p]) => `${m} ${p}`)),
    );
  });

  it('requires Idempotency-Key on every write', () => {
    for (const [method, path] of OPERATIONS.filter(([m]) => m === 'post')) {
      expect(api.paths[path][method].parameters).toContainEqual(
        expect.objectContaining({
          name: 'Idempotency-Key',
          in: 'header',
          required: true,
        }),
      );
    }
  });

  it('has the push-only websocket the server attaches', () => {
    expect(api.paths['/ws/v1/conversations'].get.operationId).toBe(
      'subscribeConversationPushes',
    );
  });
});

describe('ConversationResponse and ConversationMessage', () => {
  const conversationOk = compile('ConversationResponse');
  const pageOk = compile('ConversationPage');
  const messageOk = compile('ConversationMessage');

  it('the views match the response schemas', () => {
    const view = conversationView(conversation({ lastMessageAt: new Date() }), {
      contractId: null,
      lastMessage: null,
      unread: 2,
      rfqUpdatedSinceLastRead: true,
    });

    expect(conversationOk(view)).toBe(true);
    expect(
      conversationOk(
        conversationView(conversation({ rfqId: null, kind: 'CONTRACT' }), {
          contractId: CONTRACT_ID,
          lastMessage: sealMessage(
            {
              messageId: '00000000-0000-4000-8000-000000000001',
              conversationId: '77777777-7777-4777-8777-777777777777',
              sequence: 1,
              type: 'TEXT',
              senderUserId: null,
              senderOrganizationId: null,
              text: 'x'.repeat(500),
              listingId: null,
              systemEvent: null,
              contractId: null,
              rfqVersion: null,
              matchScore: null,
              createdAt: new Date(),
            },
            GENESIS_HASH,
          ),
          unread: 0,
          rfqUpdatedSinceLastRead: false,
        }),
      ),
    ).toBe(true);
    expect(
      pageOk({
        content: [view],
        page: 0,
        size: 20,
        totalElements: 1,
        totalPages: 1,
      }),
    ).toBe(true);
    expect(view.bindingNotice).toBe(
      (
        schemas.ConversationResponse.properties as Record<
          string,
          { const: string }
        >
      ).bindingNotice.const,
    );
    expect(BINDING_NOTICE).toBe('Chỉ điều khoản trong hợp đồng có hiệu lực');

    for (const type of MESSAGE_TYPES) {
      const message = sealMessage(
        {
          messageId: '00000000-0000-4000-8000-000000000001',
          conversationId: '77777777-7777-4777-8777-777777777777',
          sequence: 1,
          type,
          senderUserId:
            type === 'TEXT' || type === 'LISTING_CARD'
              ? '00000000-0000-4000-8000-000000000002'
              : null,
          senderOrganizationId: null,
          text: type === 'TEXT' ? 'x' : null,
          listingId:
            type === 'LISTING_CARD' || type === 'AUTO_INTRODUCTION'
              ? LISTING_ID
              : null,
          systemEvent: type === 'SYSTEM' ? 'OFFER_SENT' : null,
          contractId: null,
          rfqVersion: type === 'AUTO_INTRODUCTION' ? 2 : null,
          matchScore: type === 'AUTO_INTRODUCTION' ? '82.456' : null,
          createdAt: new Date(),
        },
        GENESIS_HASH,
      );
      expect(messageOk(messageView(message))).toBe(true);
    }
    expect(
      messageView(
        sealMessage({ ...base(), matchScore: '82.456' }, GENESIS_HASH),
      ).matchScore,
    ).toBe(82.5);
  });

  it('the message type and system event enums are the contract ones', () => {
    const props = schemas.ConversationMessage.properties as Record<
      string,
      { enum: Array<string | null> }
    >;

    expect(sorted(props.type.enum as string[])).toEqual(sorted(MESSAGE_TYPES));
    expect(
      sorted(props.systemEvent.enum.filter((v): v is string => v !== null)),
    ).toEqual(sorted(SYSTEM_EVENTS));
  });
});

describe('SendMessageRequest', () => {
  const contractAccepts = compile('SendMessageRequest');
  const codeAccepts = (body: unknown) => {
    try {
      parseSendMessageRequest(body);
      return true;
    } catch (err) {
      if (err instanceof ConversationError) return false;
      throw err;
    }
  };

  it.each([
    [{ type: 'TEXT', text: 'x' }],
    [{ type: 'TEXT', text: 'ơ'.repeat(4000) }],
    [{ type: 'LISTING_CARD', listingId: LISTING_ID }],
  ])('both accept %j', (body) => {
    expect(contractAccepts(body)).toBe(true);
    expect(codeAccepts(body)).toBe(true);
  });

  it.each([
    [{ type: 'TEXT', text: '' }],
    [{ type: 'TEXT', text: 'a'.repeat(4001) }],
    [{ type: 'TEXT' }],
    [{ type: 'TEXT', text: 'x', extra: 1 }],
    [{ type: 'LISTING_CARD', listingId: 'not-a-uuid' }],
    [{ type: 'LISTING_CARD', listingId: LISTING_ID, text: 'x' }],
    [{ type: 'AUTO_INTRODUCTION', listingId: LISTING_ID }],
    [{ type: 'SYSTEM', text: 'x' }],
  ])('both refuse %j', (body) => {
    expect(contractAccepts(body)).toBe(false);
    expect(codeAccepts(body)).toBe(false);
  });
});

function base() {
  return {
    messageId: '00000000-0000-4000-8000-000000000001',
    conversationId: '77777777-7777-4777-8777-777777777777',
    sequence: 1,
    type: 'AUTO_INTRODUCTION' as const,
    senderUserId: null,
    senderOrganizationId: null,
    text: null,
    listingId: LISTING_ID,
    systemEvent: null,
    contractId: null,
    rfqVersion: 1,
    matchScore: null,
    createdAt: new Date(),
  };
}
