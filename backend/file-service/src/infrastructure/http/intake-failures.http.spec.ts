import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import type { INestApplication } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';
import { Test } from '@nestjs/testing';
import Ajv2020 from 'ajv/dist/2020';
import addFormats from 'ajv-formats';
import { load } from 'js-yaml';
import request from 'supertest';
import type { App } from 'supertest/types';
import { ListIntakeFailuresUseCase } from '../../application/list-intake-failures.use-case';
import type {
  IntakeFailureReader,
  IntakeFailureRow,
} from '../../application/ports/intake-failures.port';
import { validate } from '../../config/env.validation';
import type { ErrorEnvelope } from './error-envelope.filter';
import { GatewayOperatorGuard } from './gateway-operator.guard';
import { IntakeFailuresController } from './intake-failures.controller';

const SECRET = 'test-gateway-secret';
const PATH = '/api/v1/admin/files/email-intake-failures';

const contract = load(
  readFileSync(
    join(
      __dirname,
      '../../../../../contracts/events/supplementary-services-api.yaml',
    ),
    'utf8',
  ),
) as {
  paths: Record<string, { get: { operationId: string; 'x-auth': string } }>;
  components: { schemas: Record<string, object> };
};
const ajv = new Ajv2020({ allErrors: true, strict: false });
addFormats(ajv);
const pageOk = ajv.compile(contract.components.schemas.EmailIntakeFailurePage);
const envelopeOk = ajv.compile({
  type: 'object',
  required: [
    'timestamp',
    'status',
    'error',
    'code',
    'message',
    'path',
    'traceId',
  ],
});

class FakeReader implements IntakeFailureReader {
  rows: IntakeFailureRow[] = [];
  asked: Array<[number, number]> = [];
  page(page: number, size: number) {
    this.asked.push([page, size]);
    return Promise.resolve({
      content: this.rows.slice(page * size, page * size + size),
      totalElements: this.rows.length,
    });
  }
}

const row = (id: string, reason: string): IntakeFailureRow => ({
  id,
  senderDomain: null,
  subject: null,
  attachmentName: null,
  reason,
  receivedAt: '2026-12-01T03:00:00.000Z',
});

describe('GET /api/v1/admin/files/email-intake-failures (listEmailIntakeFailures)', () => {
  let app: INestApplication;
  let reader: FakeReader;
  const server = () => app.getHttpServer() as App;
  const as = (role: string) => ({
    'X-Gateway-Secret': SECRET,
    'X-User-Id': 'op-1',
    'X-User-Role': role,
  });

  beforeEach(async () => {
    reader = new FakeReader();
    const moduleRef = await Test.createTestingModule({
      imports: [
        ConfigModule.forRoot({
          isGlobal: true,
          ignoreEnvFile: true,
          validate: () =>
            validate({
              GATEWAY_INTERNAL_SECRET: SECRET,
              SERVICE_INTERNAL_SECRET: 'service-test',
            }),
        }),
      ],
      controllers: [IntakeFailuresController],
      providers: [
        GatewayOperatorGuard,
        {
          provide: ListIntakeFailuresUseCase,
          useValue: new ListIntakeFailuresUseCase(reader),
        },
      ],
    }).compile();
    app = moduleRef.createNestApplication();
    await app.init();
  });
  afterEach(() => app.close());

  it('is the contract operation, OPERATOR only', () => {
    const op = contract.paths[PATH].get;
    expect(op.operationId).toBe('listEmailIntakeFailures');
    expect(op['x-auth']).toBe('OPERATOR');
  });

  it('OPERATOR gets the page in the contract shape, default page 0 size 20', async () => {
    reader.rows = [
      row(
        '0b9c6a52-3f5e-4b8e-9d1a-0b0c0d0e0f11',
        'scan.exe: type not accepted',
      ),
      row(
        '0b9c6a52-3f5e-4b8e-9d1a-0b0c0d0e0f12',
        'big.pdf: larger than 20 MiB',
      ),
    ];
    const res = await request(server())
      .get(PATH)
      .set(as('offline_access, operator'));

    expect(res.status).toBe(200);
    expect(pageOk(res.body)).toBe(true);
    expect(res.body).toEqual({
      content: reader.rows,
      page: 0,
      size: 20,
      totalElements: 2,
    });
    expect(reader.asked).toEqual([[0, 20]]);
  });

  it("answers an error with the gateway's X-Correlation-Id as traceId", async () => {
    const id = '5b1f0c52-7d0e-4c39-9d1a-2f6f0f4f7a10';
    const res = await request(server()).get(PATH).set('X-Correlation-Id', id);
    expect(res.status).toBe(401);
    expect((res.body as { traceId: string }).traceId).toBe(id);

    const invalid = await request(server())
      .get(PATH)
      .set('X-Correlation-Id', 'trace-123');
    expect((invalid.body as { traceId: string }).traceId).toMatch(
      /^[0-9a-f-]{36}$/,
    );
  });

  it('passes page and size through', async () => {
    const res = await request(server())
      .get(`${PATH}?page=3&size=100`)
      .set(as('OPERATOR'));
    expect(res.status).toBe(200);
    expect(reader.asked).toEqual([[3, 100]]);
  });

  it.each(['ADMIN', 'ARBITRATOR', 'SELLER', 'BUYER', 'INSPECTOR'])(
    '403 ROLE_FORBIDDEN for %s, and nothing is read',
    async (role: string) => {
      const res = await request(server()).get(PATH).set(as(role));
      expect(res.status).toBe(403);
      expect((res.body as ErrorEnvelope).code).toBe('ROLE_FORBIDDEN');
      expect(envelopeOk(res.body)).toBe(true);
      expect(reader.asked).toEqual([]);
    },
  );

  it('401 without the gateway secret, with a wrong one, or without a user', async () => {
    const without = (name: string) =>
      Object.fromEntries(
        Object.entries(as('OPERATOR')).filter(([key]) => key !== name),
      );
    const noSecret = without('X-Gateway-Secret');
    const noUser = without('X-User-Id');
    for (const headers of [
      noSecret,
      { ...noSecret, 'X-Gateway-Secret': 'guess' },
      noUser,
    ]) {
      const res = await request(server()).get(PATH).set(headers);
      expect(res.status).toBe(401);
    }
    expect(reader.asked).toEqual([]);
  });

  it.each(['page=-1', 'page=x', 'size=0', 'size=101', 'size=2.5'])(
    '400 VALIDATION_ERROR for %s',
    async (query: string) => {
      const res = await request(server())
        .get(`${PATH}?${query}`)
        .set(as('OPERATOR'));
      expect(res.status).toBe(400);
      expect((res.body as ErrorEnvelope).code).toBe('VALIDATION_ERROR');
    },
  );
});
