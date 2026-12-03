import type {
  SmsMessage,
  SmsPort,
  SmsReceipt,
} from '../../application/ports/sms.port';

/**
 * The `mocean` setting (design §2.3): only the numbers of SMS_REAL_NUMBERS go
 * to Mocean; every other number still goes to MailHog. The seed has many
 * made-up numbers, and sending them all to Mocean would burn the trial
 * credit.
 */
export class RoutingSmsAdapter implements SmsPort {
  constructor(
    private readonly real: SmsPort,
    private readonly fallback: SmsPort,
    private readonly realNumbers: ReadonlySet<string>,
  ) {}

  send(message: SmsMessage): Promise<SmsReceipt> {
    return this.realNumbers.has(message.to)
      ? this.real.send(message)
      : this.fallback.send(message);
  }
}
