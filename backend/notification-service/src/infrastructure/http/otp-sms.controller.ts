import {
  Controller,
  HttpCode,
  HttpStatus,
  Post,
  Req,
  UseFilters,
  UseGuards,
} from '@nestjs/common';
import type { Request } from 'express';
import { parseOtpSmsRequest } from '../../application/otp/otp-sms-request';
import { SendOtpSmsUseCase } from '../../application/otp/send-otp-sms.use-case';
import { ErrorEnvelopeFilter } from './error-envelope.filter';
import { InternalSecretGuard } from './internal-secret.guard';
import { readJsonBody } from './json-body';

/**
 * POST /internal/v1/notifications/otp-sms (golden-flow-api.yaml sendOtpSms,
 * design §2.3, D141): user-service sends the phone verification and account
 * recovery codes, synchronously. Same answers as the OTP email endpoint:
 *
 * - 200, empty body: the provider accepted the SMS, now or for an earlier
 *   call with the same requestId;
 * - 400 VALIDATION_ERROR, 401 UNAUTHORIZED;
 * - 502 OTP_SMS_PROVIDER_FAILED: not accepted, nothing is retried later;
 * - 503 OTP_SMS_IN_PROGRESS / NOTIFICATION_LOG_UNAVAILABLE: nothing sent by
 *   this call.
 *
 * Not routed by the API gateway (/internal/** is never routed).
 */
@Controller('internal/v1/notifications')
@UseGuards(InternalSecretGuard)
@UseFilters(ErrorEnvelopeFilter)
export class OtpSmsController {
  constructor(private readonly sendOtpSms: SendOtpSmsUseCase) {}

  @Post('otp-sms')
  @HttpCode(HttpStatus.OK)
  async send(@Req() req: Request): Promise<void> {
    const request = parseOtpSmsRequest(await readJsonBody(req));
    await this.sendOtpSms.execute(request);
  }
}
