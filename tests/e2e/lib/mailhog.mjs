import { config } from './config.mjs';
import { waitFor } from './poll.mjs';

/*
 * The one-time codes notification-service mails (signing, dispute
 * concession...), read back from the compose MailHog as the party would
 * read them from their inbox.
 */

async function messagesTo(address) {
  const res = await fetch(
    `${config.mailhogUrl}/api/v2/search?kind=to&query=${encodeURIComponent(address)}&limit=50`,
  );
  if (!res.ok) throw new Error(`MailHog search answered ${res.status}`);
  return (await res.json()).items;
}

const qpBytes = (text) =>
  Buffer.from(
    text.replace(/=\r?\n/g, '').replace(/=([0-9A-F]{2})/gi, (_, h) => String.fromCharCode(parseInt(h, 16))),
    'latin1',
  );

const textOf = (message) => qpBytes(message.Content.Body).toString('utf8');

/** The subject as a mail client shows it: the Vietnamese ones (D146) are RFC 2047 encoded words. */
const subjectOf = (message) =>
  (message.Content.Headers.Subject?.[0] ?? '')
    .replace(/\?=\s+=\?/g, '?==?')
    .replace(/=\?[^?]+\?([QB])\?([^?]*)\?=/gi, (_, kind, text) =>
      (kind.toUpperCase() === 'B' ? Buffer.from(text, 'base64') : qpBytes(text.replace(/_/g, ' '))).toString('utf8'),
    );

/**
 * The code of the newest mail to `address` with one of `subjects` received
 * after `since`, waiting for it to arrive.
 */
export async function otpCode(trace, address, subjects, since) {
  const wanted = [subjects].flat();
  const message = await waitFor(
    trace,
    `the "${wanted[0]}" mail to ${address}`,
    async () => {
      const mails = await messagesTo(address);
      return mails.find((m) => wanted.includes(subjectOf(m)) && new Date(m.Created) >= since) ?? null;
    },
    (m) => m !== null,
  );
  const code = /^\s*(\d{6})\s*$/m.exec(textOf(message))?.[1];
  if (!code) throw new Error(`no 6-digit code in the "${subjectOf(message)}" mail to ${address}`);
  return code;
}

/*
 * The OTP subjects per purpose, English and Vietnamese (D146): either
 * wording is the same mail, so the scenarios do not depend on which one
 * notification-service sends.
 */
export const SIGNING_SUBJECT = ['[AgriContract] Your contract signing code', '[AgriContract] Mã OTP ký hợp đồng'];
export const CANCEL_ACTIVATION_SUBJECT = [
  '[AgriContract] Your code to cancel a contract',
  '[AgriContract] Mã OTP huỷ hợp đồng',
];
export const CONCEDE_DISPUTE_SUBJECT = [
  '[AgriContract] Your code to concede a milestone dispute',
  '[AgriContract] Mã OTP chấp nhận yêu cầu của bên kia trong tranh chấp',
];
export const CONFIRM_MUTUAL_TERMINATION_SUBJECT = ['[AgriContract] Mã OTP xác nhận chấm dứt hợp đồng theo thoả thuận'];
export const TERMINATE_FOR_BREACH_SUBJECT = ['[AgriContract] Mã OTP chấm dứt hợp đồng do bên kia vi phạm'];
