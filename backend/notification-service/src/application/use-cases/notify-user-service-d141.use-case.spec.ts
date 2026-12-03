import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  LICENCE_INSPECTOR_EMAIL,
  LICENCE_INSPECTOR_ID,
  LICENCE_OPERATOR_EMAIL,
  RECOVERY_MEMBER_EMAIL,
  RECOVERY_OLD_EMAIL,
  RECOVERY_REQUEST_ID,
  RECOVERY_TOKEN,
  RECOVERY_USER_ID,
  STAFF_ACTOR_ID,
  STAFF_ADMIN_EMAIL,
  STAFF_USER_ID,
  licenceCommand,
  recoveryCommand,
  staffCommand,
} from '../../../test/support/commands';
import {
  RECOVERY_STAGES,
  STAFF_ACTIONS,
  STAFF_ROLES,
  type AccountRecoveryNoticeRequestedCommand,
  type InspectorLicenceReminderRequestedCommand,
  type StaffAccountChangedRequestedCommand,
} from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { RecipientRoleRefusedError } from '../notification-errors';
import { NotificationSender } from '../notification-sender';
import {
  NotifyAccountRecoveryNoticeUseCase,
  accountRecoveryNoticeBody,
} from './notify-account-recovery-notice.use-case';
import {
  NotifyInspectorLicenceReminderUseCase,
  inspectorLicenceReminderBody,
  licenceReminderKey,
} from './notify-inspector-licence-reminder.use-case';
import {
  NotifyStaffAccountChangedUseCase,
  staffAccountChangedBody,
} from './notify-staff-account-changed.use-case';

const WEB = 'https://app.agricontract.test';

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const sender = new NotificationSender(logs, email, {
    logger: { error: () => undefined },
  });
  return {
    logs,
    email,
    staff: new NotifyStaffAccountChangedUseCase(sender),
    licence: new NotifyInspectorLicenceReminderUseCase(sender),
    recovery: new NotifyAccountRecoveryNoticeUseCase(sender, WEB),
  };
}

/** Every line within 76 characters, except a link line. */
const expectWidth = (text: string) => {
  for (const line of text.split('\n')) {
    if (line.startsWith(WEB)) continue;
    expect(line.length).toBeLessThanOrEqual(76);
  }
};

describe('NotifyStaffAccountChangedUseCase (staff-account-changed/v1)', () => {
  const staff = (patch: Partial<StaffAccountChangedRequestedCommand> = {}) => ({
    ...staffCommand(),
    ...patch,
  });

  it('mails each other ADMIN who was locked, by whom, when and why', async () => {
    const { email, logs, staff: useCase } = setup();

    await useCase.execute(staff());

    expect(email.sent.map((m) => m.to)).toEqual([STAFF_ADMIN_EMAIL]);
    expect(email.sent[0].subject).toBe(
      '[AgriContract] Một tài khoản nhân viên vừa bị khoá',
    );
    expect(email.sent[0].body).toBe(
      [
        'Một ADMIN vừa khoá một tài khoản nhân viên trên AgriContract. Tài khoản',
        'bị khoá không đăng nhập được nữa; các việc đang chờ người đó được huỷ',
        'hoặc giao lại cho người khác.',
        '',
        `Tài khoản:       ${STAFF_USER_ID}`,
        'Vai trò:         giám định viên (INSPECTOR)',
        `Người thao tác:  ${STAFF_ACTOR_ID}`,
        'Thời điểm:       03/12/2026 10:00:00 (giờ Việt Nam)',
        'Lý do:',
        '  Nghỉ việc từ 01/12/2026.',
        '',
        'Bạn nhận thư này vì bạn là ADMIN: mỗi lần tạo, khoá hay mở khoá tài',
        'khoản nhân viên đều được báo cho mọi ADMIN khác và ghi vào chuỗi kiểm',
        'toán. Nếu việc này không đúng, hãy kiểm tra ngay trong trang quản trị và',
        'báo cho các ADMIN khác.',
        '',
      ].join('\n'),
    );
    expect(
      logs.get({
        eventId: staffCommand().eventId,
        recipientEmail: STAFF_ADMIN_EMAIL,
        notificationType: 'STAFF_ACCOUNT_CHANGED',
      }),
    ).toMatchObject({
      status: NotificationStatus.SENT,
      templateVersion: 'staff-account-changed/v1',
    });
  });

  it.each([
    ['CREATED', 'được tạo', 'Một ADMIN vừa tạo'],
    ['UNLOCKED', 'được mở khoá', 'không được khôi phục'],
  ] as const)(
    '%s has its own subject and text',
    async (action, subject, text) => {
      const { email, staff: useCase } = setup();

      await useCase.execute(staff({ action }));

      expect(email.sent[0].subject).toBe(
        `[AgriContract] Một tài khoản nhân viên vừa ${subject}`,
      );
      expect(email.sent[0].body).toContain(text);
    },
  );

  it('says a missing reason is missing, and wraps a long one within 76 characters', () => {
    for (const reason of [null, '  ']) {
      expect(staffAccountChangedBody(staff({ reason }))).toContain(
        'Lý do:\n  (không nêu)\n',
      );
    }
    for (const action of STAFF_ACTIONS) {
      for (const role of STAFF_ROLES) {
        expectWidth(
          staffAccountChangedBody(
            staff({ action, role, reason: 'Lý do rất dài '.repeat(60) }),
          ),
        );
      }
    }
  });

  it('refuses the command before mailing anyone if a recipient is not an ADMIN', async () => {
    const { email, staff: useCase } = setup();
    const command = staff({
      recipients: [
        ...staffCommand().recipients,
        { userId: null, email: 'op@x.test', role: 'OPERATOR' },
      ],
    });

    await expect(useCase.execute(command)).rejects.toBeInstanceOf(
      RecipientRoleRefusedError,
    );
    expect(email.sent).toHaveLength(0);
  });

  it('a duplicate eventId sends once', async () => {
    const { email, staff: useCase } = setup();

    await useCase.execute(staff());
    await useCase.execute(staff());

    expect(email.sent).toHaveLength(1);
  });
});

describe('NotifyInspectorLicenceReminderUseCase (inspector-licence-reminder/v1)', () => {
  const reminder = (
    patch: Partial<InspectorLicenceReminderRequestedCommand> = {},
  ) => ({ ...licenceCommand(), ...patch });

  it('mails the INSPECTOR and the OPERATOR, each their own text', async () => {
    const { email, licence } = setup();

    await licence.execute(reminder());

    expect(email.sent.map((m) => m.to)).toEqual([
      LICENCE_INSPECTOR_EMAIL,
      LICENCE_OPERATOR_EMAIL,
    ]);
    expect(email.sent.map((m) => m.subject)).toEqual([
      '[AgriContract] Giấy phép giám định sẽ hết hạn sau 7 ngày',
      '[AgriContract] Giấy phép giám định sẽ hết hạn sau 7 ngày',
    ]);
    expect(email.sent[0].body).toBe(
      [
        'Giấy phép giám định của bạn trên AgriContract sẽ hết hạn sau 7 ngày.',
        '',
        'Hết hạn lúc:     11/12/2026 00:00:00 (giờ Việt Nam)',
        '',
        'Khi giấy phép hết hạn, bạn không còn được giao việc giám định mới. Nếu',
        'đã gia hạn giấy phép, hãy gửi bản mới cho bộ phận vận hành AgriContract',
        'để cập nhật hạn.',
        '',
      ].join('\n'),
    );
    expect(email.sent[1].body).toContain(
      `\nGiám định viên:  ${LICENCE_INSPECTOR_ID}\n`,
    );
    expect(email.sent[1].body).toContain('nhập hạn mới trong trang quản trị.');
  });

  it('says the 2-day reminder is the last one, within 76 characters', () => {
    for (const recipient of licenceCommand().recipients) {
      const text = inspectorLicenceReminderBody(
        reminder({ stage: 'DAYS_2' }),
        recipient,
      );
      expect(text).toContain('sẽ hết hạn sau 2 ngày.\nĐây là lần nhắc cuối.\n');
      expectWidth(text);
    }
  });

  it('keys the log on the licence and the stage, not the event: a second publish of the same reminder sends nothing', async () => {
    const { email, logs, licence } = setup();

    await licence.execute(reminder());
    await licence.execute(
      reminder({ eventId: '0a0b0c0d-0e0f-4a1b-8c2d-3e4f5a6b7c8d' }),
    );

    expect(email.sent).toHaveLength(2);
    expect(
      logs.get({
        eventId: licenceReminderKey(reminder()),
        recipientEmail: LICENCE_INSPECTOR_EMAIL,
        notificationType: 'INSPECTOR_LICENCE_REMINDER',
      }),
    ).toMatchObject({ templateVersion: 'inspector-licence-reminder/v1' });
  });

  it('derives one key per licence, expiry instant and stage', () => {
    const key = licenceReminderKey(reminder());

    expect(key).toMatch(
      /^[0-9a-f]{8}-[0-9a-f]{4}-8[0-9a-f]{3}-a[0-9a-f]{3}-[0-9a-f]{12}$/,
    );
    expect(
      licenceReminderKey(reminder({ expiresAt: '2026-12-11T00:00:00+07:00' })),
    ).toBe(key);
    expect(licenceReminderKey(reminder({ stage: 'DAYS_2' }))).not.toBe(key);
    expect(
      licenceReminderKey(reminder({ expiresAt: '2027-12-10T17:00:00Z' })),
    ).not.toBe(key);
  });

  it('refuses a recipient who is neither the INSPECTOR nor an OPERATOR', async () => {
    const { email, licence } = setup();

    await expect(
      licence.execute(
        reminder({
          recipients: [{ userId: null, email: 'a@x.test', role: 'ADMIN' }],
        }),
      ),
    ).rejects.toBeInstanceOf(RecipientRoleRefusedError);
    expect(email.sent).toHaveLength(0);
  });
});

describe('NotifyAccountRecoveryNoticeUseCase (account-recovery-notice/v1)', () => {
  const notice = (
    patch: Partial<AccountRecoveryNoticeRequestedCommand> = {},
  ) => ({ ...recoveryCommand(), ...patch });
  const [OWN, MEMBER] = recoveryCommand().recipients;
  const LINK = `${WEB}/account-recovery/objection?requestId=${RECOVERY_REQUEST_ID}&token=${RECOVERY_TOKEN}`;

  it('tells the old email of a waiting recovery, and gives it the "Không phải tôi" link', async () => {
    const { email, logs, recovery } = setup();

    await recovery.execute(notice());

    expect(email.sent.map((m) => m.to)).toEqual([
      RECOVERY_OLD_EMAIL,
      RECOVERY_MEMBER_EMAIL,
    ]);
    expect(email.sent[0].subject).toBe(
      '[AgriContract] Có yêu cầu khôi phục tài khoản',
    );
    expect(email.sent[0].body).toBe(
      [
        'Có người vừa yêu cầu khôi phục tài khoản AgriContract của bạn',
        'bằng giấy tờ tùy thân, để đổi email hoặc số điện thoại của tài khoản.',
        'Bộ phận vận hành đã đối chiếu giấy tờ.',
        '',
        'Nếu không ai phản đối, thông tin liên hệ mới có hiệu lực lúc:',
        '07/12/2026 11:00:00 (giờ Việt Nam)',
        'Trong thời gian chờ, tài khoản không ký được hợp đồng.',
        '',
        'Nếu bạn không yêu cầu việc này, hãy bấm "Không phải tôi" để dừng',
        'yêu cầu ngay:',
        LINK,
        '',
      ].join('\n'),
    );
    expect(
      logs.get({
        eventId: recoveryCommand().eventId,
        recipientEmail: RECOVERY_OLD_EMAIL,
        notificationType: 'ACCOUNT_RECOVERY_NOTICE',
      }),
    ).toMatchObject({ templateVersion: 'account-recovery-notice/v1' });
  });

  it('tells another member it is a member account, names it, and gives the same link', () => {
    const text = accountRecoveryNoticeBody(notice(), MEMBER, WEB);

    expect(text).toContain(
      'tài khoản AgriContract của một thành viên\ntrong tổ chức của bạn\n',
    );
    expect(text).toContain(`\nTài khoản:       ${RECOVERY_USER_ID}\n`);
    expect(text).toContain(
      'Nếu thành viên này không yêu cầu việc này, hãy bấm "Không phải tôi"',
    );
    expect(text).toContain(`\n${LINK}\n`);
  });

  it('without a token or a request id, says to tell the operators instead of linking', () => {
    for (const patch of [
      { objectionLinkToken: null },
      { objectionLinkToken: ' ' },
      { requestId: null },
    ]) {
      const text = accountRecoveryNoticeBody(notice(patch), OWN, WEB);
      expect(text).not.toContain('/account-recovery/objection');
      expect(text).toContain('hãy báo ngay cho bộ phận vận hành AgriContract.');
    }
  });

  it('without waitUntil, says 2 business days', () => {
    expect(
      accountRecoveryNoticeBody(notice({ waitUntil: null }), OWN, WEB),
    ).toContain('trong 2 ngày làm việc');
  });

  it.each([
    ['STOPPED', 'Yêu cầu khôi phục tài khoản đã dừng', 'Không phải tôi'],
    ['COMPLETED', 'Tài khoản đã được khôi phục', 'đã có hiệu lực'],
    ['RECOVERED_BY_PHONE', 'Email của tài khoản đã được đổi', 'làm lại SIM'],
  ] as const)(
    '%s has its own subject and text, with no link',
    async (stage, subject, text) => {
      const { email, recovery } = setup();

      await recovery.execute(notice({ stage }));

      expect(email.sent[0].subject).toBe(`[AgriContract] ${subject}`);
      expect(email.sent[0].body).toContain(text);
      expect(email.sent[0].body).not.toContain('/account-recovery/objection');
    },
  );

  it('tells the old email it no longer signs in after a recovery by phone, and only it', () => {
    const command = notice({ stage: 'RECOVERED_BY_PHONE' });

    expect(accountRecoveryNoticeBody(command, OWN, WEB)).toContain(
      'Email này không còn dùng để đăng nhập AgriContract.',
    );
    expect(accountRecoveryNoticeBody(command, MEMBER, WEB)).not.toContain(
      'Email này không còn',
    );
  });

  it('keeps every line within 76 characters but the link, for every stage and reader', () => {
    for (const stage of RECOVERY_STAGES) {
      for (const recipient of [OWN, MEMBER]) {
        expectWidth(
          accountRecoveryNoticeBody(notice({ stage }), recipient, WEB),
        );
        expectWidth(
          accountRecoveryNoticeBody(
            notice({ stage, waitUntil: null, objectionLinkToken: null }),
            recipient,
            WEB,
          ),
        );
      }
    }
  });

  it('refuses a staff recipient: staff accounts are not recovered', async () => {
    const { email, recovery } = setup();

    await expect(
      recovery.execute(
        notice({
          recipients: [{ userId: null, email: 'a@x.test', role: 'ADMIN' }],
        }),
      ),
    ).rejects.toBeInstanceOf(RecipientRoleRefusedError);
    expect(email.sent).toHaveLength(0);
  });
});
