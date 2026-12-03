import { createTransport } from 'nodemailer';
import {
  decodeMimeWords,
  mailSubject,
  mailText,
  type MailHogMessage,
} from '../../../test/support/mailhog';

/**
 * The int-specs read MailHog's raw messages through test/support/mailhog.
 * This round trip through nodemailer, as NodemailerEmailAdapter sends, checks
 * that the helpers give back the Vietnamese subject and text (D146).
 */
describe('test/support/mailhog decoding', () => {
  const subject =
    '[AgriContract] Khoản tiền cọc ký quỹ bị treo đã có kết quả ngân hàng';
  const text = [
    'Hợp đồng:     8b6f3c1e-2a4d-4f7b-9c1e-0d2a3b4c5d6e',
    'Số tiền:      150.000.000 ₫',
    'a'.repeat(64),
    'Một dòng tiếng Việt khá dài để nodemailer phải ngắt mềm dòng quoted-printable.',
    '',
  ].join('\n');

  async function raw(): Promise<MailHogMessage> {
    const info = await createTransport({
      streamTransport: true,
      buffer: true,
    }).sendMail({
      from: 'noreply@agricontract.com',
      to: 'ops@test.com',
      subject,
      text,
      textEncoding: 'quoted-printable',
    });
    const message = (info.message as Buffer).toString('utf8');
    const split = message.indexOf('\r\n\r\n');
    const headers: Record<string, string[]> = {};
    for (const line of message
      .slice(0, split)
      .replace(/\r\n\s+/g, ' ')
      .split('\r\n')) {
      const colon = line.indexOf(':');
      headers[line.slice(0, colon)] = [line.slice(colon + 1).trim()];
    }
    return { Content: { Headers: headers, Body: message.slice(split + 4) } };
  }

  it('decodes the encoded-word subject', async () => {
    const mail = await raw();

    expect(mail.Content.Headers.Subject?.[0]).toMatch(/^=\?UTF-8\?Q\?/);
    expect(mailSubject(mail)).toBe(subject);
  });

  it('decodes the quoted-printable text', async () => {
    expect(mailText(await raw())).toBe(text);
  });

  it('leaves a plain ASCII subject as it is', () => {
    expect(decodeMimeWords('[AgriContract] plain')).toBe(
      '[AgriContract] plain',
    );
  });
});
