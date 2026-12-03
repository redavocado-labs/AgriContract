/**
 * Reads a MailHog message as the recipient's mail client shows it. MailHog
 * keeps the raw message: the Vietnamese subjects (D146) arrive as RFC 2047
 * encoded words and the bodies as quoted-printable, so the int-specs decode
 * both before they compare text.
 */

export interface MailHogMessage {
  ID?: string;
  Created?: string;
  Content: {
    Headers: Record<string, string[] | undefined>;
    Body: string;
  };
}

function bytesOf(encoding: string, raw: string): Buffer {
  switch (encoding.toLowerCase()) {
    case 'quoted-printable':
      return Buffer.from(
        raw
          .replace(/=\r?\n/g, '')
          .replace(/=([0-9A-F]{2})/gi, (_, hex: string) =>
            String.fromCharCode(parseInt(hex, 16)),
          ),
        'latin1',
      );
    case 'base64':
      return Buffer.from(raw, 'base64');
    default:
      return Buffer.from(raw, 'utf8');
  }
}

/** "=?UTF-8?Q?...?=" and "=?UTF-8?B?...?=" words decoded; adjacent words joined. */
export function decodeMimeWords(value: string): string {
  return value
    .replace(/\?=\s+=\?/g, '?==?')
    .replace(
      /=\?([^?]+)\?([QB])\?([^?]*)\?=/gi,
      (_, _charset: string, kind: string, text: string) =>
        kind.toUpperCase() === 'B'
          ? Buffer.from(text, 'base64').toString('utf8')
          : bytesOf('quoted-printable', text.replace(/_/g, ' ')).toString(
              'utf8',
            ),
    );
}

/** The decoded subject. */
export function mailSubject(mail: {
  Content: { Headers: Record<string, string[] | undefined> };
}): string {
  return decodeMimeWords(mail.Content.Headers.Subject?.[0] ?? '');
}

/** The decoded text of a single-part mail, with LF line ends. */
export function mailText(mail: MailHogMessage): string {
  const encoding =
    mail.Content.Headers['Content-Transfer-Encoding']?.[0] ?? '7bit';
  return bytesOf(encoding, mail.Content.Body)
    .toString('utf8')
    .replace(/\r\n/g, '\n');
}
