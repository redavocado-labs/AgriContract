import {
  EmailDeliveryError,
  type EmailPort,
} from '../../application/ports/email.port';
import { failureCode } from '../../application/notification-errors';
import {
  SmsDeliveryError,
  type SmsMessage,
  type SmsPort,
  type SmsReceipt,
} from '../../application/ports/sms.port';
import { SMS_SUBJECT } from '../../application/otp/otp-sms-template';

/** The domain of the MailHog stand-in address of a phone number. */
export const SMS_MAIL_DOMAIN = 'sms.local';

/**
 * The default SMS adapter (design §2.3): the text goes by mail to
 * `<number>@sms.local`, subject `SMS`, so dev, CI and a rehearsal see mails
 * and SMS side by side in MailHog. `email` must send to SMS_MAIL_HOST, not
 * MAIL_HOST: nothing leaves the machine, even with a real SMTP provider.
 */
export class MailHogSmsAdapter implements SmsPort {
  constructor(private readonly email: EmailPort) {}

  async send({ to, text }: SmsMessage): Promise<SmsReceipt> {
    try {
      return await this.email.send({
        to: `${to}@${SMS_MAIL_DOMAIN}`,
        subject: SMS_SUBJECT,
        body: text,
      });
    } catch (err) {
      throw new SmsDeliveryError(
        err instanceof EmailDeliveryError ? err.code : failureCode(err),
      );
    }
  }
}
