import { failureCode } from '../../application/notification-errors';
import {
  SmsDeliveryError,
  type SmsMessage,
  type SmsPort,
  type SmsReceipt,
} from '../../application/ports/sms.port';

/** MoceanAPI's send-SMS endpoint (design §2.3). */
export const MOCEAN_SMS_URL = 'https://rest.moceanapi.com/rest/2/sms';

/**
 * Inside the caller's read timeout of at least 5 s (#167), as the OTP SMTP
 * timeouts are, so a slow provider is a 502 the caller sees. An SMS Mocean
 * accepted just as we gave up is still delivered: the same known limitation
 * as the OTP email.
 */
export const MOCEAN_TIMEOUT_MS = 4_000;

export interface MoceanOptions {
  token: string;
  /** `mocean-from`; Mocean replaces it with its registered sender on a trial account. */
  from: string;
  url?: string;
  timeoutMs?: number;
  /** Replaced in tests. */
  fetch?: typeof fetch;
}

interface MoceanAnswer {
  messages?: Array<{ status?: unknown; msgid?: unknown }>;
}

/**
 * MoceanAPI (design §2.3): `POST /rest/2/sms` with `Authorization: Bearer`
 * and a form-urlencoded body (multipart is answered "missing parameter").
 * Accepted = HTTP 200 and `messages[0].status` 0 with a `msgid`, which is the
 * provider id kept in the log. Failures become codes only: Mocean's texts
 * quote the number.
 */
export class MoceanSmsAdapter implements SmsPort {
  private readonly fetch: typeof fetch;
  private readonly url: string;
  private readonly timeoutMs: number;

  constructor(private readonly options: MoceanOptions) {
    this.fetch = options.fetch ?? fetch;
    this.url = options.url ?? MOCEAN_SMS_URL;
    this.timeoutMs = options.timeoutMs ?? MOCEAN_TIMEOUT_MS;
  }

  async send({ to, text }: SmsMessage): Promise<SmsReceipt> {
    let response: Response;
    try {
      response = await this.fetch(this.url, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${this.options.token}`,
          'Content-Type': 'application/x-www-form-urlencoded',
        },
        body: new URLSearchParams({
          'mocean-from': this.options.from,
          'mocean-to': to,
          'mocean-text': text,
          'mocean-resp-format': 'json',
        }).toString(),
        signal: AbortSignal.timeout(this.timeoutMs),
      });
    } catch (err) {
      throw new SmsDeliveryError(networkCode(err));
    }

    let answer: MoceanAnswer;
    try {
      answer = (await response.json()) as MoceanAnswer;
    } catch {
      throw new SmsDeliveryError(`MOCEAN_HTTP_${response.status}`);
    }
    if (response.status !== 200) {
      throw new SmsDeliveryError(`MOCEAN_HTTP_${response.status}`);
    }
    const message = answer?.messages?.[0];
    const status = message?.status;
    if (status !== 0 && status !== '0') {
      throw new SmsDeliveryError(
        typeof status === 'number' || /^\d{1,4}$/.test(String(status))
          ? `MOCEAN_STATUS_${String(status)}`
          : 'MOCEAN_NO_STATUS',
      );
    }
    const msgid =
      typeof message?.msgid === 'string' ? message.msgid.trim() : '';
    return {
      providerMessageId: msgid.length > 0 && msgid.length <= 255 ? msgid : null,
    };
  }
}

function networkCode(err: unknown): string {
  if ((err as { name?: unknown } | null)?.name === 'TimeoutError') {
    return 'TIMEOUT';
  }
  const cause = (err as { cause?: unknown } | null)?.cause;
  return cause !== undefined ? failureCode(cause) : failureCode(err);
}
