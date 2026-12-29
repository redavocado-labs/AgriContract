import { createTransport } from 'nodemailer';
import { otpRequest, verifyEmailRequest } from '../../../test/support/otp';
import { CONTRACT_OTP_PURPOSES } from './otp-email-request';
import {
  ACTIVATION_CANCEL_OTP_LOG_BODY,
  ACTIVATION_CANCEL_OTP_SUBJECT,
  CONCEDE_DISPUTE_OTP_LOG_BODY,
  CONFIRM_MUTUAL_TERMINATION_OTP_LOG_BODY,
  CONFIRM_MUTUAL_TERMINATION_OTP_SUBJECT,
  TERMINATE_FOR_BREACH_OTP_LOG_BODY,
  TERMINATE_FOR_BREACH_OTP_SUBJECT,
  CONCEDE_DISPUTE_OTP_SUBJECT,
  OTP_EMAIL_LOG_BODY,
  OTP_EMAIL_SUBJECT,
  SETTLE_DISPUTE_OTP_LOG_BODY,
  SETTLE_DISPUTE_OTP_SUBJECT,
  VERIFY_EMAIL_OTP_LOG_BODY,
  VERIFY_EMAIL_OTP_SUBJECT,
  renderOtpEmail,
} from './otp-email-template';

describe('renderOtpEmail', () => {
  const request = otpRequest({ expiresAt: '2026-11-04T10:15:00Z' });
  const { subject, body } = renderOtpEmail(request);
  const lines = body.split('\n');

  it('keeps the code out of the subject', () => {
    expect(subject).toBe(OTP_EMAIL_SUBJECT);
    expect(subject).not.toContain(request.otpCode);
  });

  it('puts the code on a line of its own, then the contract and the full hash', () => {
    expect(lines).toContain(request.otpCode);
    expect(lines).toContain('Hợp đồng: ctr-otp-1');
    expect(lines).toContain(request.signedContentHash);
  });

  it('shows the expiry in Vietnam time, dd/MM/yyyy', () => {
    expect(lines).toContain('Hết hạn: 04/11/2026 17:15:00 (giờ Việt Nam)');
  });

  it('converts an expiry sent with an offset', () => {
    expect(
      renderOtpEmail(otpRequest({ expiresAt: '2026-11-04T23:30:00+07:00' }))
        .body,
    ).toContain('Hết hạn: 04/11/2026 23:30:00 (giờ Việt Nam)');
  });

  /*
   * otp-email/v2 is stored in rows already written: adding a purpose must not
   * change a byte of the signing email.
   */
  it('renders the signing email exactly as otp-email/v2 always has', () => {
    expect(body).toBe(
      [
        'Dùng mã dùng một lần này để ký hợp đồng trên AgriContract:',
        '',
        '482913',
        '',
        'Hợp đồng: ctr-otp-1',
        'Hết hạn: 04/11/2026 17:15:00 (giờ Việt Nam)',
        '',
        'Trước khi nhập mã, hãy kiểm tra mã vân tay (SHA-256) của hợp đồng',
        'hiển thị trên màn hình là:',
        'a'.repeat(64),
        '',
        'Không đưa mã này cho bất kỳ ai. Nhân viên AgriContract không bao giờ',
        'hỏi mã này. Nếu bạn không yêu cầu ký hợp đồng này, hãy bỏ qua email.',
      ].join('\n'),
    );
  });

  describe('purpose CANCEL_ACTIVATION', () => {
    const cancel = otpRequest({ purpose: 'CANCEL_ACTIVATION' });
    const mail = renderOtpEmail(cancel);
    const cancelLines = mail.body.split('\n');

    it('has its own subject, without the code', () => {
      expect(mail.subject).toBe(ACTIVATION_CANCEL_OTP_SUBJECT);
      expect(mail.subject).not.toBe(OTP_EMAIL_SUBJECT);
      expect(mail.subject).not.toContain(cancel.otpCode);
    });

    it('says the code confirms a cancel request, not a signature', () => {
      expect(mail.body).toContain('xác nhận yêu cầu huỷ hợp đồng');
      expect(mail.body).toContain('Nếu bạn không yêu cầu huỷ');
      expect(mail.body).not.toContain('để ký');
    });

    it('carries the code, the contract, the expiry and the full hash', () => {
      expect(cancelLines).toContain(cancel.otpCode);
      expect(cancelLines).toContain('Hợp đồng: ctr-otp-1');
      expect(cancelLines).toContain(
        'Hết hạn: 04/11/2026 17:15:00 (giờ Việt Nam)',
      );
      expect(cancelLines).toContain(cancel.signedContentHash);
    });

    it('stores its own placeholder body, which holds no code', () => {
      expect(ACTIVATION_CANCEL_OTP_LOG_BODY).toContain(
        'otp-activation-cancel/v2',
      );
      expect(ACTIVATION_CANCEL_OTP_LOG_BODY).not.toMatch(/\d{6}/);
    });
  });

  /*
   * #493 (D57): the whole of otp-concede-dispute/v2 and otp-settle-dispute/v2,
   * pinned so a later edit is a new version, not a silent change.
   */
  describe('purpose CONCEDE_DISPUTE', () => {
    const concede = otpRequest({ purpose: 'CONCEDE_DISPUTE' });
    const mail = renderOtpEmail(concede);

    it('has its own subject, without the code', () => {
      expect(mail.subject).toBe(CONCEDE_DISPUTE_OTP_SUBJECT);
      expect(mail.subject).not.toContain(concede.otpCode);
    });

    it('renders otp-concede-dispute/v2 exactly', () => {
      expect(mail.body).toBe(
        [
          'Dùng mã dùng một lần này để xác nhận bạn chấp nhận yêu cầu của bên',
          'kia trong tranh chấp về một đợt giao của hợp đồng trên AgriContract.',
          '',
          '482913',
          '',
          'Hợp đồng: ctr-otp-1',
          'Hết hạn: 04/11/2026 17:15:00 (giờ Việt Nam)',
          '',
          'Trước khi nhập mã, hãy kiểm tra mã vân tay (SHA-256) của hợp đồng',
          'hiển thị trên màn hình là:',
          'a'.repeat(64),
          '',
          'Khi bạn nhập mã, tranh chấp kết thúc theo yêu cầu của bên kia.',
          'Trước khi nhập mã, không có gì thay đổi.',
          '',
          'Không đưa mã này cho bất kỳ ai. Nhân viên AgriContract không bao giờ',
          'hỏi mã này. Nếu bạn không yêu cầu chấp nhận trong tranh chấp này,',
          'hãy bỏ qua email: không có gì thay đổi nếu không có mã.',
        ].join('\n'),
      );
    });

    it('stores its own placeholder body, which holds no code', () => {
      expect(CONCEDE_DISPUTE_OTP_LOG_BODY).toContain('otp-concede-dispute/v2');
      expect(CONCEDE_DISPUTE_OTP_LOG_BODY).not.toMatch(/\d{6}/);
    });
  });

  describe('purpose SETTLE_DISPUTE', () => {
    const settle = otpRequest({ purpose: 'SETTLE_DISPUTE' });
    const mail = renderOtpEmail(settle);

    it('has its own subject, without the code', () => {
      expect(mail.subject).toBe(SETTLE_DISPUTE_OTP_SUBJECT);
      expect(mail.subject).not.toBe(CONCEDE_DISPUTE_OTP_SUBJECT);
      expect(mail.subject).not.toContain(settle.otpCode);
    });

    it('renders otp-settle-dispute/v2 exactly', () => {
      expect(mail.body).toBe(
        [
          'Dùng mã dùng một lần này để xác nhận số tiền thoả thuận bạn đã đề',
          'xuất hoặc chấp nhận trong tranh chấp về một đợt giao của hợp đồng',
          'trên AgriContract.',
          '',
          '482913',
          '',
          'Hợp đồng: ctr-otp-1',
          'Hết hạn: 04/11/2026 17:15:00 (giờ Việt Nam)',
          '',
          'Trước khi nhập mã, hãy kiểm tra mã vân tay (SHA-256) của hợp đồng',
          'hiển thị trên màn hình là:',
          'a'.repeat(64),
          '',
          'Không có gì được ghi nhận trước khi bạn nhập mã. Đề xuất sau đó chờ',
          'bên kia trả lời; chấp nhận thì tranh chấp kết thúc theo số tiền đã',
          'thoả thuận.',
          '',
          'Không đưa mã này cho bất kỳ ai. Nhân viên AgriContract không bao giờ',
          'hỏi mã này. Nếu bạn không đề xuất hay chấp nhận thoả thuận nào, hãy',
          'bỏ qua email: không có gì thay đổi nếu không có mã.',
        ].join('\n'),
      );
    });

    it('stores its own placeholder body, which holds no code', () => {
      expect(SETTLE_DISPUTE_OTP_LOG_BODY).toContain('otp-settle-dispute/v2');
      expect(SETTLE_DISPUTE_OTP_LOG_BODY).not.toMatch(/\d{6}/);
    });
  });

  /*
   * #841 (D137): the whole of otp-confirm-mutual-termination/v2 and
   * otp-terminate-for-breach/v1.
   */
  describe('purpose CONFIRM_MUTUAL_TERMINATION', () => {
    const confirm = otpRequest({ purpose: 'CONFIRM_MUTUAL_TERMINATION' });
    const mail = renderOtpEmail(confirm);

    it('has its own subject, without the code', () => {
      expect(mail.subject).toBe(CONFIRM_MUTUAL_TERMINATION_OTP_SUBJECT);
      expect(mail.subject).not.toContain(confirm.otpCode);
    });

    it('renders otp-confirm-mutual-termination/v2 exactly', () => {
      expect(mail.body).toBe(
        [
          'Dùng mã dùng một lần này để xác nhận bạn đồng ý chấm dứt hợp đồng',
          'theo đề nghị của bên kia trên AgriContract.',
          '',
          '482913',
          '',
          'Hợp đồng: ctr-otp-1',
          'Hết hạn: 04/11/2026 17:15:00 (giờ Việt Nam)',
          '',
          'Trước khi nhập mã, hãy kiểm tra mã vân tay (SHA-256) của hợp đồng',
          'hiển thị trên màn hình là:',
          'a'.repeat(64),
          '',
          'Khi bạn nhập mã, hợp đồng chấm dứt theo thoả thuận: các đợt chưa tất',
          'toán dừng lại, tiền cọc còn lại hoàn về đúng chủ, tiền các đợt đã phong',
          'tỏa chưa cân hoàn bên mua, không bên nào bị phạt hay khoá uy tín. Việc',
          'này không làm lại được. Trước khi nhập mã, không có gì thay đổi.',
          '',
          'Không đưa mã này cho bất kỳ ai. Nhân viên AgriContract không bao giờ',
          'hỏi mã này. Nếu bạn không đồng ý chấm dứt hợp đồng này, hãy bỏ qua',
          'email: không có gì thay đổi nếu không có mã.',
        ].join('\n'),
      );
    });

    it('stores its own placeholder body, which holds no code', () => {
      expect(CONFIRM_MUTUAL_TERMINATION_OTP_LOG_BODY).toContain(
        'otp-confirm-mutual-termination/v2',
      );
      expect(CONFIRM_MUTUAL_TERMINATION_OTP_LOG_BODY).not.toMatch(/\d{6}/);
    });
  });

  describe('purpose TERMINATE_FOR_BREACH', () => {
    const breach = otpRequest({ purpose: 'TERMINATE_FOR_BREACH' });
    const mail = renderOtpEmail(breach);

    it('has its own subject, without the code', () => {
      expect(mail.subject).toBe(TERMINATE_FOR_BREACH_OTP_SUBJECT);
      expect(mail.subject).not.toBe(CONFIRM_MUTUAL_TERMINATION_OTP_SUBJECT);
      expect(mail.subject).not.toContain(breach.otpCode);
    });

    it('renders otp-terminate-for-breach/v1 exactly', () => {
      expect(mail.body).toBe(
        [
          'Dùng mã dùng một lần này để xác nhận yêu cầu chấm dứt hợp đồng do',
          'bên kia vi phạm, theo quyết định đã có hiệu lực trên AgriContract.',
          '',
          '482913',
          '',
          'Hợp đồng: ctr-otp-1',
          'Hết hạn: 04/11/2026 17:15:00 (giờ Việt Nam)',
          '',
          'Trước khi nhập mã, hãy kiểm tra mã vân tay (SHA-256) của hợp đồng',
          'hiển thị trên màn hình là:',
          'a'.repeat(64),
          '',
          'Khi bạn nhập mã, hợp đồng chấm dứt: bên vi phạm mất toàn bộ tiền cọc',
          'và chịu phạt theo hợp đồng, tiền cọc của bạn được hoàn, tiền các đợt',
          'đã phong tỏa chưa cân hoàn bên mua. Việc này không làm lại được.',
          'Trước khi nhập mã, không có gì thay đổi.',
          '',
          'Không đưa mã này cho bất kỳ ai. Nhân viên AgriContract không bao giờ',
          'hỏi mã này. Nếu bạn không yêu cầu chấm dứt hợp đồng này, hãy bỏ qua',
          'email: không có gì thay đổi nếu không có mã.',
        ].join('\n'),
      );
    });

    it('stores its own placeholder body, which holds no code', () => {
      expect(TERMINATE_FOR_BREACH_OTP_LOG_BODY).toContain(
        'otp-terminate-for-breach/v1',
      );
      expect(TERMINATE_FOR_BREACH_OTP_LOG_BODY).not.toMatch(/\d{6}/);
    });
  });

  describe('purpose VERIFY_EMAIL (#344)', () => {
    const verify = verifyEmailRequest();
    const mail = renderOtpEmail(verify);

    it('has its own subject, without the code', () => {
      expect(mail.subject).toBe(VERIFY_EMAIL_OTP_SUBJECT);
      expect(mail.subject).not.toContain(verify.otpCode);
    });

    /*
     * The whole of otp-verify-email/v2: the code, its expiry in Vietnam time, and what to do if you did not register. No contract wording.
     */
    it('renders otp-verify-email/v2 exactly', () => {
      expect(mail.body).toBe(
        [
          'Dùng mã dùng một lần này để xác thực địa chỉ email của tài khoản',
          'AgriContract:',
          '',
          '730158',
          '',
          'Hết hạn: 04/11/2026 17:15:00 (giờ Việt Nam)',
          '',
          'Không đưa mã này cho bất kỳ ai. Nhân viên AgriContract không bao giờ',
          'hỏi mã này. Nếu bạn không đăng ký AgriContract, hãy bỏ qua email:',
          'địa chỉ không được xác thực nếu không có mã.',
        ].join('\n'),
      );
    });

    it('says nothing about a contract, a signature or a fingerprint', () => {
      // \b: "AgriContract" is the product name, not a contract.
      expect(mail.body).not.toMatch(/hợp đồng|\bký\b|vân tay|SHA-256/i);
      expect(mail.subject).not.toMatch(/hợp đồng/i);
    });

    it('stores its own placeholder body, which holds no code', () => {
      expect(VERIFY_EMAIL_OTP_LOG_BODY).toContain('otp-verify-email/v2');
      expect(VERIFY_EMAIL_OTP_LOG_BODY).not.toMatch(/\d{6}/);
    });

    it('keeps every line within 76 characters', () => {
      const long = renderOtpEmail(
        verifyEmailRequest({ expiresAt: '2026-12-31T23:59:59.999Z' }),
      ).body;
      for (const line of long.split('\n')) {
        expect(line.length).toBeLessThanOrEqual(76);
      }
    });
  });

  it.each(CONTRACT_OTP_PURPOSES)(
    'keeps every %s line within 76 characters for a 66-character contract id',
    (purpose) => {
      const long = renderOtpEmail(
        otpRequest({
          purpose,
          contractId: 'c'.repeat(66),
          expiresAt: '2026-12-31T23:59:59.999Z',
        }),
      ).body;
      for (const line of long.split('\n')) {
        expect(line.length).toBeLessThanOrEqual(76);
      }
    },
  );

  it.each(CONTRACT_OTP_PURPOSES)(
    'sends the %s email as quoted-printable, with the code, contract id and hash unbroken',
    async (purpose) => {
      const contractId = 'otp-it-8b6f3c1e-2a4d-4f7b-9c1e-0d2a3b4c5d6e';
      const mail = renderOtpEmail(otpRequest({ contractId, purpose }));
      const info = await createTransport({
        streamTransport: true,
        buffer: true,
      }).sendMail({
        from: 'noreply@agricontract.com',
        to: 'buyer1@test.com',
        subject: mail.subject,
        text: mail.body,
        textEncoding: 'quoted-printable',
      });
      // Normalized: the stream transport's newline style is not under test.
      const raw = (info.message as Buffer)
        .toString('utf8')
        .replace(/\r\n/g, '\n');

      expect(raw).toContain('Content-Transfer-Encoding: quoted-printable');
      expect(raw).toContain(`\n${request.otpCode}\n`);
      expect(raw).toContain(`${contractId}\n`);
      expect(raw).toContain(`\n${request.signedContentHash}\n`);
    },
  );

  it('stores a placeholder body that holds no code', () => {
    expect(OTP_EMAIL_LOG_BODY).not.toMatch(/\d{6}/);
  });
});
