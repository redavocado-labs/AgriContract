import { runWithCorrelationId } from '@agricontract/eventing';
import { FakeEmailPort, FakeSmsPort } from '../../../test/support/fakes';
import { SmsDeliveryError } from '../../application/ports/sms.port';
import { validate } from '../../config/env.validation';
import { smsPortOf } from '../../otp-email.module';
import { MailHogSmsAdapter } from './mailhog-sms.adapter';
import { MOCEAN_SMS_URL, MoceanSmsAdapter } from './mocean-sms.adapter';
import { RoutingSmsAdapter } from './routing-sms.adapter';

const MESSAGE = { to: '84912345678', text: 'AgriContract: mã\n615204' };

describe('MailHogSmsAdapter', () => {
  it('mails the text to <number>@sms.local with the subject SMS', async () => {
    const email = new FakeEmailPort();

    await expect(new MailHogSmsAdapter(email).send(MESSAGE)).resolves.toEqual({
      providerMessageId: '<fake-1@provider.test>',
    });
    expect(email.sent).toEqual([
      { to: '84912345678@sms.local', subject: 'SMS', body: MESSAGE.text },
    ]);
  });

  it('turns a refused mail into an SmsDeliveryError with the SMTP code', async () => {
    const email = new FakeEmailPort();
    email.failFor.add('84912345678@sms.local');

    await expect(
      new MailHogSmsAdapter(email).send(MESSAGE),
    ).rejects.toMatchObject({
      name: 'SmsDeliveryError',
      code: 'EENVELOPE/550',
    });
  });
});

describe('MoceanSmsAdapter', () => {
  const answer = (status: number, body: unknown) =>
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    });

  const adapter = (fetchImpl: jest.Mock) =>
    new MoceanSmsAdapter({
      token: 'apit-secret-token',
      from: 'AgriContract',
      fetch: fetchImpl,
    });

  it('does not send our correlationId to the provider (D185)', async () => {
    const fetchImpl = jest.fn(() =>
      Promise.resolve(answer(200, { messages: [{ status: 0, msgid: 'm-1' }] })),
    );

    await runWithCorrelationId('5b1f0c52-7d0e-4c39-9d1a-2f6f0f4f7a10', () =>
      adapter(fetchImpl).send(MESSAGE),
    );

    const [, init] = fetchImpl.mock.calls[0] as unknown as [
      string,
      RequestInit,
    ];
    expect(new Headers(init.headers).has('X-Correlation-Id')).toBe(false);
  });

  it('posts a form-urlencoded body with the bearer token, and keeps the msgid', async () => {
    const fetchImpl = jest.fn(() =>
      Promise.resolve(
        answer(200, {
          messages: [{ status: 0, receiver: '84912345678', msgid: 'm-123' }],
        }),
      ),
    );

    await expect(adapter(fetchImpl).send(MESSAGE)).resolves.toEqual({
      providerMessageId: 'm-123',
    });
    const [url, init] = fetchImpl.mock.calls[0] as unknown as [
      string,
      RequestInit,
    ];
    expect(url).toBe(MOCEAN_SMS_URL);
    expect(init.method).toBe('POST');
    expect(init.headers).toEqual({
      Authorization: 'Bearer apit-secret-token',
      'Content-Type': 'application/x-www-form-urlencoded',
    });
    expect(
      Object.fromEntries(new URLSearchParams(init.body as string)),
    ).toEqual({
      'mocean-from': 'AgriContract',
      'mocean-to': '84912345678',
      'mocean-text': MESSAGE.text,
      'mocean-resp-format': 'json',
    });
  });

  it.each([
    [
      'a refusal status',
      answer(200, {
        messages: [{ status: 1, err_msg: 'Number 84912345678 is invalid' }],
      }),
      'MOCEAN_STATUS_1',
    ],
    [
      'an HTTP error',
      answer(401, { status: 1, err_msg: 'Authorization failed' }),
      'MOCEAN_HTTP_401',
    ],
    ['no message status', answer(200, {}), 'MOCEAN_NO_STATUS'],
    [
      'a body that is not JSON',
      new Response('<html>', { status: 502 }),
      'MOCEAN_HTTP_502',
    ],
  ])(
    'rejects %s with a code that quotes nothing',
    async (_case, response, code) => {
      const failure = adapter(jest.fn(() => Promise.resolve(response))).send(
        MESSAGE,
      );

      await expect(failure).rejects.toBeInstanceOf(SmsDeliveryError);
      await expect(failure).rejects.toMatchObject({ code });
      await expect(failure).rejects.not.toThrow(/84912345678|apit-secret/);
    },
  );

  it('a timeout is TIMEOUT', async () => {
    const timeout = Object.assign(new Error('aborted'), {
      name: 'TimeoutError',
    });

    await expect(
      adapter(jest.fn(() => Promise.reject(timeout))).send(MESSAGE),
    ).rejects.toMatchObject({ code: 'TIMEOUT' });
  });

  it('a msgid that is blank names no provider id, and the SMS still counts', async () => {
    const fetchImpl = jest.fn(() =>
      Promise.resolve(answer(200, { messages: [{ status: '0', msgid: ' ' }] })),
    );

    await expect(adapter(fetchImpl).send(MESSAGE)).resolves.toEqual({
      providerMessageId: null,
    });
  });
});

describe('RoutingSmsAdapter and smsPortOf', () => {
  it('sends the real numbers through Mocean and every other number to MailHog', async () => {
    const real = new FakeSmsPort();
    const fallback = new FakeSmsPort();
    const port = new RoutingSmsAdapter(
      real,
      fallback,
      new Set(['84912345678']),
    );

    await port.send(MESSAGE);
    await port.send({ ...MESSAGE, to: '84900000001' });

    expect(real.sent.map((m) => m.to)).toEqual(['84912345678']);
    expect(fallback.sent.map((m) => m.to)).toEqual(['84900000001']);
  });

  it('builds MailHog alone by default, and never calls Mocean', async () => {
    const email = new FakeEmailPort();
    const fetchImpl = jest.fn();
    const port = smsPortOf(
      validate({
        GATEWAY_INTERNAL_SECRET: 'gateway-test',
        SERVICE_INTERNAL_SECRET: 'service-test',
      }).sms,
      email,
      fetchImpl,
    );

    await port.send(MESSAGE);

    expect(email.sent.map((m) => m.to)).toEqual(['84912345678@sms.local']);
    expect(fetchImpl).not.toHaveBeenCalled();
  });

  it('with mocean, calls Mocean for a listed number only', async () => {
    const email = new FakeEmailPort();
    const fetchImpl = jest.fn(() =>
      Promise.resolve(
        new Response(
          JSON.stringify({ messages: [{ status: 0, msgid: 'm' }] }),
          {
            status: 200,
          },
        ),
      ),
    );
    const port = smsPortOf(
      validate({
        SMS_ADAPTER: 'mocean',
        SMS_REAL_NUMBERS: '84912345678',
        MOCEAN_API_TOKEN: 'apit-x',
        GATEWAY_INTERNAL_SECRET: 'gateway-test',
        SERVICE_INTERNAL_SECRET: 'service-test',
      }).sms,
      email,
      fetchImpl,
    );

    await port.send(MESSAGE);
    await port.send({ ...MESSAGE, to: '84900000001' });

    expect(fetchImpl).toHaveBeenCalledTimes(1);
    expect(email.sent.map((m) => m.to)).toEqual(['84900000001@sms.local']);
  });
});
