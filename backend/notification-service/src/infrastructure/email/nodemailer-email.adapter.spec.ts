import { createServer, type AddressInfo } from 'node:net';
import { ConfigService } from '@nestjs/config';
import { createTransport } from 'nodemailer';
import { validate, type AppConfig } from '../../config/env.validation';
import { EmailDeliveryError } from '../../application/ports/email.port';
import {
  NodemailerEmailAdapter,
  OTP_SMTP_TIMEOUTS,
  sentMessageId,
  smtpFailureCode,
  type CreateMailTransport,
} from './nodemailer-email.adapter';

function adapterWith(sendMail: jest.Mock, env: Record<string, string> = {}) {
  const create = jest.fn(() => ({ sendMail })) as unknown as jest.Mock &
    CreateMailTransport;
  const config = new ConfigService<AppConfig, true>(
    validate({
      GATEWAY_INTERNAL_SECRET: 'gateway-test',
      SERVICE_INTERNAL_SECRET: 'service-test',
      ...env,
    }),
  );
  return { adapter: new NodemailerEmailAdapter(config, create), create };
}

describe('NodemailerEmailAdapter', () => {
  it('uses plain SMTP without auth or STARTTLS, like the Java config', () => {
    const { create } = adapterWith(jest.fn(), {
      MAIL_HOST: 'mailhog',
      MAIL_PORT: '1025',
    });

    expect(create).toHaveBeenCalledWith({
      host: 'mailhog',
      port: 1025,
      secure: false,
      ignoreTLS: true,
      connectionTimeout: 10_000,
      greetingTimeout: 10_000,
      socketTimeout: 30_000,
    });
  });

  it.each([
    ['STARTTLS', '587', 'false', false],
    ['implicit TLS', '465', 'true', true],
  ])('requires TLS with a login: %s', (_case, port, MAIL_SECURE, secure) => {
    const { create } = adapterWith(jest.fn(), {
      MAIL_PORT: port,
      MAIL_USER: 'demo@example.test',
      MAIL_PASSWORD: 'app-password',
      MAIL_SECURE,
    });

    expect(create).toHaveBeenCalledWith(
      expect.objectContaining({
        secure,
        requireTLS: true,
        auth: { user: 'demo@example.test', pass: 'app-password' },
      }),
    );
    expect(create).not.toHaveBeenCalledWith(
      expect.objectContaining({ ignoreTLS: true }),
    );
  });

  it('never logs in to a server without STARTTLS, and the error has no password', async () => {
    const received: string[] = [];
    const server = createServer((socket) => {
      socket.write('220 plain ESMTP\r\n');
      socket.on('error', () => undefined);
      socket.on('data', (data) => {
        const command = data.toString();
        received.push(command);
        socket.write(
          /^EHLO/i.test(command)
            ? '250-plain\r\n250 AUTH PLAIN LOGIN\r\n'
            : '502 not implemented\r\n',
        );
      });
    });
    await new Promise<void>((done) => server.listen(0, '127.0.0.1', done));
    try {
      const config = new ConfigService<AppConfig, true>(
        validate({
          GATEWAY_INTERNAL_SECRET: 'gateway-test',
          SERVICE_INTERNAL_SECRET: 'service-test',
          MAIL_HOST: '127.0.0.1',
          MAIL_PORT: String((server.address() as AddressInfo).port),
          MAIL_USER: 'demo@example.test',
          MAIL_PASSWORD: 'app-password',
        }),
      );
      const adapter = new NodemailerEmailAdapter(config, createTransport);

      const err: unknown = await adapter
        .send({ to: 'a@x.test', subject: 's', body: 'b' })
        .catch((e: unknown) => e);

      expect(err).toBeInstanceOf(EmailDeliveryError);
      expect(String(err)).not.toContain('app-password');
      expect(received.join('')).toMatch(/STARTTLS/);
      expect(received.join('')).not.toMatch(/AUTH|MAIL FROM/i);
    } finally {
      server.close();
    }
  });

  it('uses the given timeouts (OTP: well below the caller read timeout of 5s)', () => {
    const create = jest.fn(() => ({
      sendMail: jest.fn(),
    })) as unknown as jest.Mock & CreateMailTransport;
    const config = new ConfigService<AppConfig, true>(
      validate({
        GATEWAY_INTERNAL_SECRET: 'gateway-test',
        SERVICE_INTERNAL_SECRET: 'service-test',
      }),
    );

    new NodemailerEmailAdapter(config, create, OTP_SMTP_TIMEOUTS);

    expect(create).toHaveBeenCalledWith(
      expect.objectContaining({
        connectionTimeout: 1_000,
        greetingTimeout: 1_000,
        socketTimeout: 2_500,
      }),
    );
    const { connectionTimeout, greetingTimeout, socketTimeout } =
      OTP_SMTP_TIMEOUTS;
    expect(connectionTimeout + greetingTimeout + socketTimeout).toBeLessThan(
      5_000,
    );
  });

  it('sends a plain text mail from MAIL_FROM', async () => {
    const sendMail = jest.fn().mockResolvedValue({ messageId: 'm-1' });
    const { adapter } = adapterWith(sendMail, {
      MAIL_FROM: 'noreply@example.test',
    });

    await adapter.send({
      to: 'seller@example.test',
      subject: '[AgriContract] Category proposal approved',
      body: 'Your proposed category "Cà phê Robusta" has been approved.',
    });

    expect(sendMail).toHaveBeenCalledWith({
      from: 'noreply@example.test',
      to: 'seller@example.test',
      subject: '[AgriContract] Category proposal approved',
      text: 'Your proposed category "Cà phê Robusta" has been approved.',
      textEncoding: 'quoted-printable',
    });
    expect(
      (sendMail.mock.calls[0] as [Record<string, unknown>])[0],
    ).not.toHaveProperty('html');
  });

  it('sends attachments after the text, as given', async () => {
    const sendMail = jest.fn().mockResolvedValue({ messageId: 'm-2' });
    const { adapter } = adapterWith(sendMail);
    const content = Buffer.from('%PDF-1.7');

    await adapter.send({
      to: 'buyer@example.test',
      subject: 's',
      body: 'b',
      attachments: [
        { filename: 'contract.pdf', contentType: 'application/pdf', content },
      ],
    });

    expect(
      (sendMail.mock.calls[0] as [Record<string, unknown>])[0],
    ).toMatchObject({
      text: 'b',
      attachments: [
        { filename: 'contract.pdf', contentType: 'application/pdf', content },
      ],
    });
  });

  it('sends no attachments property for an empty list', async () => {
    const sendMail = jest.fn().mockResolvedValue({});
    const { adapter } = adapterWith(sendMail);

    await adapter.send({
      to: 'a@x.test',
      subject: 's',
      body: 'b',
      attachments: [],
    });

    expect(
      (sendMail.mock.calls[0] as [Record<string, unknown>])[0],
    ).not.toHaveProperty('attachments');
  });

  it('defaults from to noreply@agricontract.com', async () => {
    const sendMail = jest.fn().mockResolvedValue({});
    const { adapter } = adapterWith(sendMail);

    await adapter.send({ to: 'a@x.test', subject: 's', body: 'b' });

    expect(
      (sendMail.mock.calls[0] as [Record<string, unknown>])[0],
    ).toMatchObject({
      from: 'noreply@agricontract.com',
    });
  });

  /*
   * The log keeps the provider's id with the sent time (design §8), so the
   * adapter has to report what the server answered. It is evidence only: an
   * email the server accepted is sent whether or not it named an id, so a
   * missing one must never turn into a failure (which would send a second
   * copy on the retry).
   */
  describe('provider message id', () => {
    it('reports the Message-ID the server accepted', async () => {
      const sendMail = jest
        .fn()
        .mockResolvedValue({ messageId: '<abc123@agricontract.test>' });
      const { adapter } = adapterWith(sendMail);

      await expect(
        adapter.send({ to: 'a@x.test', subject: 's', body: 'b' }),
      ).resolves.toEqual({ providerMessageId: '<abc123@agricontract.test>' });
    });

    it.each([
      ['no id at all', {}],
      ['a blank id', { messageId: '   ' }],
      ['nothing but the id missing', { response: '250 OK' }],
    ])('succeeds with a null id when the server gives %s', async (_c, info) => {
      const { adapter } = adapterWith(jest.fn().mockResolvedValue(info));

      await expect(
        adapter.send({ to: 'a@x.test', subject: 's', body: 'b' }),
      ).resolves.toEqual({ providerMessageId: null });
    });

    it('survives a transport that resolves with nothing', async () => {
      const { adapter } = adapterWith(jest.fn().mockResolvedValue(undefined));

      await expect(
        adapter.send({ to: 'a@x.test', subject: 's', body: 'b' }),
      ).resolves.toEqual({ providerMessageId: null });
    });

    it('trims the id, as a header value may arrive padded', () => {
      expect(sentMessageId({ messageId: ' <abc@x.test> ' })).toBe(
        '<abc@x.test>',
      );
    });
  });

  describe('errors carry a code only, never an address (review #172)', () => {
    async function rejectionOf(error: unknown): Promise<unknown> {
      const { adapter } = adapterWith(jest.fn().mockRejectedValue(error));
      try {
        await adapter.send({
          to: 'buyer.nguyen@example.test',
          subject: 's',
          body: 'b',
        });
      } catch (err) {
        return err;
      }
      throw new Error('send() did not reject');
    }

    it('turns an SMTP rejection into EmailDeliveryError(EENVELOPE/550)', async () => {
      const smtp = Object.assign(
        new Error(
          "Can't send mail - all recipients were rejected: 550 5.1.1 <buyer.nguyen@example.test>: Recipient address rejected",
        ),
        {
          code: 'EENVELOPE',
          responseCode: 550,
          rejected: ['buyer.nguyen@example.test'],
        },
      );

      const err = await rejectionOf(smtp);

      expect(err).toBeInstanceOf(EmailDeliveryError);
      expect((err as EmailDeliveryError).code).toBe('EENVELOPE/550');
      expect((err as Error).message).toBe(
        'email delivery failed (EENVELOPE/550)',
      );
      expect((err as Error).cause).toBeUndefined();
      expect(JSON.stringify(err)).not.toContain('@');
    });

    it('uses the first inner code of an AggregateError (localhost on ::1 and 127.0.0.1)', async () => {
      const refused = (address: string) =>
        Object.assign(new Error(`connect ECONNREFUSED ${address}`), {
          code: 'ECONNREFUSED',
        });

      const err = await rejectionOf(
        new AggregateError(
          [refused('::1:1025'), refused('127.0.0.1:1025')],
          '',
        ),
      );

      expect((err as Error).message).toBe(
        'email delivery failed (ECONNREFUSED)',
      );
    });

    it('falls back to the error class name when there is no code', async () => {
      const err = await rejectionOf(
        new TypeError('<buyer.nguyen@example.test>'),
      );

      expect((err as Error).message).toBe('email delivery failed (TypeError)');
    });
  });
});

describe('smtpFailureCode', () => {
  it('ignores codes that do not look like codes', () => {
    expect(
      smtpFailureCode(Object.assign(new Error('x'), { code: 'a b <c@d>' })),
    ).toBe('Error');
    expect(smtpFailureCode('oops')).toBe('UNKNOWN');
  });
});
