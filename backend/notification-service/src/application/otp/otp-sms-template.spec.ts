import { otpSmsRequest } from '../../../test/support/otp';
import { OTP_SMS_TEMPLATES, renderOtpSms } from './otp-sms-template';

describe('renderOtpSms (otp-sms-*/v1)', () => {
  it('says what the code is for, the code on its own line, the expiry in Vietnam time, and not to share it', () => {
    expect(renderOtpSms(otpSmsRequest())).toBe(
      [
        'AgriContract: mã xác minh số điện thoại của bạn là',
        '615204',
        'Hết hạn: 04/11/2026 17:15:00 (giờ Việt Nam).',
        'Không đưa mã này cho bất kỳ ai.',
      ].join('\n'),
    );
  });

  it('names the recovery code as such', () => {
    expect(
      renderOtpSms(otpSmsRequest({ purpose: 'RECOVER_ACCOUNT' })),
    ).toMatch(/^AgriContract: mã lấy lại tài khoản của bạn là\n615204\n/);
  });

  it('stores a placeholder that holds no code, per purpose', () => {
    for (const template of Object.values(OTP_SMS_TEMPLATES)) {
      expect(template.logBody).toContain(template.kind.templateVersion);
      expect(template.logBody).not.toMatch(/\d{6}/);
    }
  });
});
